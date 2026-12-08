package com.ct.project;

import com.ct.rbac.Role;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public final class ProjectDtos {

    private ProjectDtos() {
    }

    public record CreateProjectRequest(@NotBlank @Size(max = 200) String name) {
    }

    public record ProjectResponse(Long id, String name, Role myRole) {
    }

    public record AddMemberRequest(
            @NotBlank String phone,
            @Size(max = 120) String name,
            @NotNull Role role) {
    }

    public record MemberResponse(Long memberId, Long userId, String phone, String name, Role role, Instant addedAt) {

        static MemberResponse from(ProjectMember member) {
            return new MemberResponse(member.getId(), member.getUser().getId(), member.getUser().getPhone(),
                    member.getUser().getName(), member.getRole(), member.getCreatedAt());
        }
    }
}
