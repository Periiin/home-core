package com.turtlewiki.homecore.common;

import cn.dev33.satoken.stp.StpUtil;

public final class AuthUtil {

    private AuthUtil() {
    }

    public static long userId() {
        return StpUtil.getLoginIdAsLong();
    }

    public static boolean isAdmin() {
        return StpUtil.hasRole("ADMIN");
    }
}
