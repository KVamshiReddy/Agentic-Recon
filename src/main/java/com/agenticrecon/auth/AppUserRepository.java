package com.agenticrecon.auth;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {

    Optional<AppUser> findByUsername(String username);

    Optional<AppUser> findByCompanyIdAndUsername(Long companyId, String username);

    Optional<AppUser> findByInviteHash(String inviteHash);

    List<AppUser> findByCompanyIdAndRoleOrderByUsernameAsc(Long companyId, Role role);

    boolean existsByUsername(String username);

    List<AppUser> findByCompanyIdOrderByUsernameAsc(Long companyId);

    long countByCompanyIdAndRoleAndEnabledTrue(Long companyId, Role role);

}
