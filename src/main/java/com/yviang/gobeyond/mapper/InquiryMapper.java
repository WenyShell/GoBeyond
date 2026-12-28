package com.yviang.gobeyond.mapper;

import com.yviang.gobeyond.entity.Inquiry;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 咨询Mapper接口
 */
@Mapper
public interface InquiryMapper {

    /**
     * 根据ID查询咨询
     */
    Inquiry selectById(Long id);

    /**
     * 根据咨询编号查询
     */
    Inquiry selectByInquiryNo(String inquiryNo);

    /**
     * 根据用户ID查询咨询列表
     */
    List<Inquiry> selectByUserId(@Param("userId") Long userId);

    /**
     * 根据状态查询咨询
     */
    List<Inquiry> selectByStatus(@Param("status") Integer status);

    /**
     * 根据类型查询咨询
     */
    List<Inquiry> selectByType(@Param("type") String type);

    /**
     * 查询待处理咨询
     */
    List<Inquiry> selectPendingInquiries();

    /**
     * 插入咨询
     */
    int insert(Inquiry inquiry);

    /**
     * 更新咨询
     */
    int update(Inquiry inquiry);

    /**
     * 更新咨询状态
     */
    int updateStatus(@Param("id") Long id, @Param("status") Integer status);

    /**
     * 回复咨询
     */
    int reply(@Param("id") Long id, @Param("replyContent") String replyContent, @Param("repliedBy") Long repliedBy);

    /**
     * 根据ID删除咨询
     */
    int deleteById(Long id);

    /**
     * 查询所有已绑定用户的咨询记录，供推荐引擎解析 {@code [source=tour_detail id=N]} 隐式意向。
     *
     * @return 用户咨询记录列表
     */
    List<Inquiry> selectUserInquiriesForRecommendation();
}
