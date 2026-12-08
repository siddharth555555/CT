package com.ct.user.dto;

import com.ct.user.AppUser;

public record UserResponse(Long id, String phone, String name) {

    public static UserResponse from(AppUser user) {
        return new UserResponse(user.getId(), user.getPhone(), user.getName());
    }
}
