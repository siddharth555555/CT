package com.ct.user;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {

    Optional<AppUser> findByPhone(String phone);

    /** Id -> user for the given ids (nulls and repeats ignored), in one query; for "by whom" on list pages. */
    default Map<Long, AppUser> byIds(Collection<Long> ids) {
        return findAllById(ids.stream().filter(Objects::nonNull).distinct().toList()).stream()
                .collect(Collectors.toMap(AppUser::getId, Function.identity()));
    }
}
