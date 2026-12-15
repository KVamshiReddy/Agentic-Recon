package com.agenticrecon.auth;

import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Optional;

/** Loads a person for Spring Security to check their password at sign-in. */
@Service
@RequiredArgsConstructor
public class AppUserDetailsService implements UserDetailsService {

    private final AppUserRepository userRepository;
    private final CompanyRepository companyRepository;

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) {
        String normalized = username.strip().toLowerCase(Locale.ROOT);
        Optional<AppUser> user = userRepository.findByUsername(normalized);
        if (user.isEmpty()) {
            throw new UsernameNotFoundException("No user " + normalized);
        }
        Company company = companyRepository.findById(user.get().getCompanyId())
                .orElseThrow(() -> new IllegalStateException("User " + normalized + " has no company"));
        return SignedInUser.person(user.get(), company);
    }

}
