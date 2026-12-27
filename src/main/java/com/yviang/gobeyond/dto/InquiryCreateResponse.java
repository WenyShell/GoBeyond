package com.yviang.gobeyond.dto;

import com.yviang.gobeyond.entity.Inquiry;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 咨询回执与详情 DTO（同时提供 createTime 与 createdAt 字段）
 */
@Data
public class InquiryCreateResponse {

    private Long id;
    private String inquiryNo;
    private Integer status;
    private String type;
    private String name;
    private String phone;
    private String email;
    private String destination;
    private LocalDate travelDate;
    private Integer peopleCount;
    private String budget;
    private String content;
    private String replyContent;
    private LocalDateTime replyTime;
    private LocalDateTime createTime;
    private LocalDateTime createdAt;

    public static InquiryCreateResponse from(Inquiry inquiry) {
        InquiryCreateResponse response = new InquiryCreateResponse();
        response.setId(inquiry.getId());
        response.setInquiryNo(inquiry.getInquiryNo());
        response.setStatus(inquiry.getStatus());
        response.setType(inquiry.getType());
        response.setName(inquiry.getName());
        response.setPhone(inquiry.getPhone());
        response.setEmail(inquiry.getEmail());
        response.setDestination(inquiry.getDestination());
        response.setTravelDate(inquiry.getTravelDate());
        response.setPeopleCount(inquiry.getPeopleCount());
        response.setBudget(inquiry.getBudget());
        response.setContent(inquiry.getContent());
        response.setReplyContent(inquiry.getReplyContent());
        response.setReplyTime(inquiry.getReplyTime());
        response.setCreateTime(inquiry.getCreateTime());
        response.setCreatedAt(inquiry.getCreateTime());
        return response;
    }
}
