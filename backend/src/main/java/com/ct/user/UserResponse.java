package com.ct.user;

public record UserResponse(Long id, String phone, String name, boolean admin) {

    public static UserResponse from(AppUser user) {
        return new UserResponse(user.getId(), user.getPhone(), user.getName(), user.isAdmin());
    }
}
