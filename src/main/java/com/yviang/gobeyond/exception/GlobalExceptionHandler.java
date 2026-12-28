package com.yviang.gobeyond.exception;

import com.yviang.gobeyond.common.Result;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.Collections;
import java.util.Map;

/**
 * 全局 REST 异常处理器，统一收敛业务异常、参数校验异常、数据层约束异常与系统兜底异常。
 *
 * <p><b>响应契约与错误语义</b>：</p>
 * <ul>
 *   <li>所有异常响应统一使用 {@link Result} 包装，同时保持 HTTP 状态码与业务 {@code code} 语义一致；</li>
 *   <li>确定性写拒绝（唯一键冲突 409、完整性约束违背 422、受控写拒绝 422）附加 {@code data.outcome="rejected"}，
 *       便于前端区分“明确未落库”与“不确定结果”；</li>
 *   <li>未知 500 内部异常绝不透出内部堆栈或数据库细节，且不标记 {@code outcome="rejected"}。</li>
 * </ul>
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Map<String, String> REJECTED_OUTCOME = Collections.singletonMap("outcome", "rejected");

    /**
     * 处理请求参数或业务前置条件不合法异常（HTTP 400）。
     *
     * @param ex 参数错误异常
     * @return 400 响应体
     */
    @ExceptionHandler(BadRequestException.class)
    public ResponseEntity<Result<Void>> handleBadRequest(BadRequestException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Result.error(400, ex.getMessage()));
    }

    /**
     * 处理未登录或认证失效异常（HTTP 401）。
     *
     * @param ex 未认证异常
     * @return 401 响应体
     */
    @ExceptionHandler(UnauthorizedException.class)
    public ResponseEntity<Result<Void>> handleUnauthorized(UnauthorizedException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(Result.error(401, ex.getMessage()));
    }

    /**
     * 处理无权访问或越权操作异常（HTTP 403）。
     *
     * @param ex 鉴权拒绝异常
     * @return 403 响应体
     */
    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<Result<Void>> handleForbidden(ForbiddenException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(Result.error(403, ex.getMessage()));
    }

    /**
     * 处理目标业务实体不存在异常（HTTP 404）。
     *
     * @param ex 资源不存在异常
     * @return 404 响应体
     */
    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<Result<Void>> handleNotFound(NotFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Result.error(404, ex.getMessage()));
    }

    /**
     * 处理状态机冲突或资源唯一性冲突异常（HTTP 409）。
     *
     * @param ex 业务冲突异常
     * @return 409 响应体
     */
    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<Result<Map<String, String>>> handleConflict(ConflictException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Result.error(409, ex.getMessage(), REJECTED_OUTCOME));
    }

    /**
     * 处理频控/冷却限流异常（HTTP 429 / 业务码 429）。
     *
     * @param ex 限流异常
     * @return 429 响应体
     */
    @ExceptionHandler(TooManyRequestsException.class)
    public ResponseEntity<Result<Void>> handleTooManyRequests(TooManyRequestsException ex) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .body(Result.error(429, ex.getMessage()));
    }

    /**
     * 处理 {@code @Valid} 请求体字段校验失败异常，提取首条字段提示返回 400。
     *
     * @param ex Spring 参数绑定校验异常
     * @return 400 响应体
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Result<Void>> handleMethodArgumentNotValid(MethodArgumentNotValidException ex) {
        FieldError fieldError = ex.getBindingResult().getFieldError();
        String message = (fieldError != null && fieldError.getDefaultMessage() != null)
                ? fieldError.getDefaultMessage()
                : "请求参数校验失败";
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Result.error(400, message));
    }

    /**
     * 处理方法参数级 Bean Validation 约束违背异常（HTTP 400）。
     *
     * @param ex 约束违背异常
     * @return 400 响应体
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Result<Void>> handleConstraintViolation(ConstraintViolationException ex) {
        String message = ex.getConstraintViolations().stream()
                .map(ConstraintViolation::getMessage)
                .findFirst()
                .orElse("请求参数校验失败");
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Result.error(400, message));
    }

    /**
     * 处理 JSON 语法错误或严格反序列化器拒绝的非合法字段类型（HTTP 400）。
     *
     * @param ex 消息不可读异常
     * @return 400 响应体
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Result<Void>> handleMessageNotReadable(HttpMessageNotReadableException ex) {
        log.warn("Failed to parse HTTP request body: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Result.error(400, "请求体格式错误或字段类型不合法"));
    }

    /**
     * 处理路径变量、Query 参数类型不匹配或必填参数缺失异常（HTTP 400）。
     *
     * @param ex 请求参数绑定异常
     * @return 400 响应体
     */
    @ExceptionHandler({
            MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class,
            ServletRequestBindingException.class
    })
    public ResponseEntity<Result<Void>> handleRequestBinding(Exception ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Result.error(400, "请求参数格式不正确"));
    }

    /**
     * 处理数据库唯一索引冲突异常（HTTP 409，并显式标记 {@code outcome=rejected}）。
     *
     * @param ex 唯一键冲突异常
     * @return 409 写拒绝响应体
     */
    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<Result<Map<String, String>>> handleDuplicateKey(DuplicateKeyException ex) {
        log.warn("Database duplicate key rejected write: {}", ex.getMostSpecificCause().getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Result.error(409, "数据冲突，提交未被保存，请重试", REJECTED_OUTCOME));
    }

    /**
     * 处理数据库外键/非空/长度等完整性约束违背异常（HTTP 422，标记 {@code outcome=rejected}）。
     *
     * @param ex 数据完整性违背异常
     * @return 422 写拒绝响应体
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Result<Map<String, String>>> handleDataIntegrityViolation(DataIntegrityViolationException ex) {
        log.warn("Database integrity constraint rejected write: {}", ex.getMostSpecificCause().getMessage());
        return ResponseEntity.status(HttpStatusCode.valueOf(422))
                .body(Result.error(422, "数据不满足存储约束，提交未被保存，请检查后重试", REJECTED_OUTCOME));
    }

    /**
     * 处理业务层显式写拒绝异常（HTTP 422，标记 {@code outcome=rejected}）。
     *
     * @param ex 受控写拒绝异常
     * @return 422 写拒绝响应体
     */
    @ExceptionHandler(WriteRejectedException.class)
    public ResponseEntity<Result<Map<String, String>>> handleWriteRejected(WriteRejectedException ex) {
        log.warn("Controlled write rejection: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatusCode.valueOf(422))
                .body(Result.error(422, ex.getMessage(), REJECTED_OUTCOME));
    }

    /**
     * 处理静态资源或未映射路由访问异常（HTTP 404）。
     *
     * @param ex 资源未找到异常
     * @return 404 响应体
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<Result<Void>> handleNoResourceFound(NoResourceFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Result.error(404, "请求的资源不存在"));
    }

    /**
     * 处理不支持的 HTTP 请求方法异常（HTTP 405）。
     *
     * @param ex 请求方法不支持异常
     * @return 405 响应体
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<Result<Void>> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .body(Result.error(405, "不支持的请求方法"));
    }

    /**
     * 处理不支持的 Content-Type 媒体类型异常（HTTP 415）。
     *
     * @param ex 媒体类型不支持异常
     * @return 415 响应体
     */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<Result<Void>> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex) {
        return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
                .body(Result.error(415, "不支持的请求内容类型"));
    }

    /**
     * 兜底处理未预期系统异常（HTTP 500），隐藏内部实现细节且严禁附加 {@code outcome=rejected}。
     *
     * @param ex 未知异常
     * @return 500 通用错误响应体
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<Void>> handleUnexpectedException(Exception ex) {
        log.error("Unhandled exception occurred", ex);
        // 未知结果 5xx 严禁标记 outcome=rejected，防止调用方误判为安全未落库而重复提交
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Result.error(500, "系统繁忙，请稍后重试"));
    }
}
