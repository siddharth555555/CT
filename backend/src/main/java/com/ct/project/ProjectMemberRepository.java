package com.ct.project;

import com.ct.rbac.Role;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ProjectMemberRepository extends JpaRepository<ProjectMember, Long> {

    /** The user's active membership on a project, if any. */
    Optional<ProjectMember> findByProjectIdAndUserIdAndRemovedAtIsNull(Long projectId, Long userId);

    /** Any membership row (active or removed), used to bring back a removed member. */
    Optional<ProjectMember> findByProjectIdAndUserId(Long projectId, Long userId);

    @EntityGraph(attributePaths = "project")
    List<ProjectMember> findByUserIdAndRemovedAtIsNullOrderByIdAsc(Long userId);

    @EntityGraph(attributePaths = "user")
    List<ProjectMember> findByProjectIdAndRemovedAtIsNullOrderByIdAsc(Long projectId);

    @EntityGraph(attributePaths = "user")
    Optional<ProjectMember> findByIdAndProjectId(Long id, Long projectId);

    long countByProjectIdAndRoleAndRemovedAtIsNull(Long projectId, Role role);
}
