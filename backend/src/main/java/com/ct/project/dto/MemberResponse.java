package com.ct.project.dto;

import com.ct.project.ProjectMember;
import com.ct.rbac.Role;

import java.time.Instant;

/**
 * @param memberId id to use when removing this member
 * @param addedAt  when the membership row was created
 */
public record MemberResponse(Long memberId, Long userId, String phone, String name, Role role, Instant addedAt) {

    public static MemberResponse from(ProjectMember member) {
        return new MemberResponse(member.getId(), member.getUser().getId(), member.getUser().getPhone(),
                member.getUser().getName(), member.getRole(), member.getCreatedAt());
    }
}
