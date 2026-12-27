package com.yviang.gobeyond.controller;

import com.yviang.gobeyond.common.Result;
import com.yviang.gobeyond.dto.InquiryCreateRequest;
import com.yviang.gobeyond.dto.InquiryCreateResponse;
import com.yviang.gobeyond.entity.User;
import com.yviang.gobeyond.exception.UnauthorizedException;
import com.yviang.gobeyond.service.InquiryService;
import com.yviang.gobeyond.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 咨询控制器
 */
@RestController
@RequestMapping("/api/inquiries")
@RequiredArgsConstructor
@CrossOrigin
public class InquiryController {

    private final InquiryService inquiryService;
    private final UserService userService;

    /**
     * 提交咨询（必须登录，仅接受白名单 DTO 字段，用户归属仅取自服务端会话）
     */
    @PostMapping
    public Result<InquiryCreateResponse> submitInquiry(@RequestBody InquiryCreateRequest request) {
        Long userId = requireCurrentUserId();
        InquiryCreateResponse created = inquiryService.submitInquiry(request, userId);
        return Result.success(created);
    }

    /**
     * 获取当前登录用户的咨询记录列表（按创建时间倒序）
     */
    @GetMapping("/mine")
    public Result<List<InquiryCreateResponse>> getMyInquiries() {
        Long userId = requireCurrentUserId();
        return Result.success(inquiryService.getMyInquiries(userId));
    }

    /**
     * 获取单条咨询详情（强校验本人归属，越权 403，不存在 404）
     */
    @GetMapping("/{id}")
    public Result<InquiryCreateResponse> getInquiryDetail(@PathVariable Long id) {
        Long userId = requireCurrentUserId();
        return Result.success(inquiryService.getInquiryDetailForUser(id, userId));
    }

    private Long requireCurrentUserId() {
        User user = userService.getCurrentUser();
        if (user == null || user.getId() == null) {
            throw new UnauthorizedException("请先登录");
        }
        return user.getId();
    }
}
