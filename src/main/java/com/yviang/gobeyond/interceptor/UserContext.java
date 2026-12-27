package com.yviang.gobeyond.interceptor;

import com.yviang.gobeyond.entity.User;

/**
 * 用户上下文工具类
 */
public class UserContext {
    
    private static final ThreadLocal<User> USER_HOLDER = new ThreadLocal<>();
    
    /**
     * 设置当前用户
     */
    public static void set(User user) {
        USER_HOLDER.set(user);
    }
    
    /**
     * 获取当前用户
     */
    public static User get() {
        return USER_HOLDER.get();
    }
    
    /**
     * 获取当前用户ID
     */
    public static Long getCurrentUserId() {
        User user = get();
        return user != null ? user.getId() : null;
    }
    
    /**
     * 获取当前用户名
     */
    public static String getCurrentUsername() {
        User user = get();
        return user != null ? user.getUsername() : null;
    }
    
    /**
     * 清除当前用户
     */
    public static void clear() {
        USER_HOLDER.remove();
    }
}