package com.yviang.gobeyond.service;

import com.yviang.gobeyond.dto.InquiryCreateRequest;
import com.yviang.gobeyond.dto.InquiryCreateResponse;

import java.util.List;

/**
 * 咨询服务接口
 */
public interface InquiryService {

    /**
     * 提交咨询（服务端绑定当前会话用户）
     */
    InquiryCreateResponse submitInquiry(InquiryCreateRequest request, Long userId);

    /**
     * 获取当前登录用户的咨询记录列表（按创建时间倒序）
     */
    List<InquiryCreateResponse> getMyInquiries(Long userId);

    /**
     * 获取单条咨询详情（强校验本人归属）
     */
    InquiryCreateResponse getInquiryDetailForUser(Long inquiryId, Long userId);
}
