package com.agenticrecon.auth;

import com.agenticrecon.audit.AuditService;
import com.agenticrecon.common.TradingCalendar;
import com.agenticrecon.common.error.BadRequestException;
import com.agenticrecon.common.error.ConflictException;
import com.agenticrecon.common.error.NotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/**
 * API keys for agents and other programs.
 *
 * A key looks like {@code ark_} followed by 64 hex characters (32 random
 * bytes). Only its SHA-256 hash is stored. A plain hash is enough here, unlike
 * for passwords: the key is long and random, so it cannot be guessed from its
 * hash, and a fast hash keeps every request cheap.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ApiKeyService {

    public static final String KEY_START = "ark_";
    private static final int PREFIX_LENGTH = 12;
    /** lastUsedAt is updated at most this often, so a busy agent does not write on every request. */
    private static final long LAST_USED_EVERY_SECONDS = 60;

    private final ApiKeyRepository apiKeyRepository;
    private final CompanyRepository companyRepository;
    private final AuditService auditService;
    private final TradingCalendar calendar;
    private final SecureRandom random = new SecureRandom();

    @Transactional(readOnly = true)
    public List<ApiKey> list(Long companyId) {
        return apiKeyRepository.findByCompanyIdOrderByCreatedAtDesc(companyId);
    }

    @Transactional
    public CreatedApiKeyResponse create(Long companyId, CreateApiKeyRequest request, String actor) {
        String name = request.name().strip();
        if (request.role() != Role.AGENT && request.role() != Role.OPERATOR) {
            throw new BadRequestException("role must be AGENT or OPERATOR");
        }
        if (apiKeyRepository.existsByCompanyIdAndName(companyId, name)) {
            throw new ConflictException("An API key named '" + name + "' already exists");
        }

        byte[] secret = new byte[32];
        random.nextBytes(secret);
        String key = KEY_START + HexFormat.of().formatHex(secret);

        ApiKey apiKey = apiKeyRepository.save(ApiKey.builder()
                .companyId(companyId)
                .name(name)
                .keyPrefix(key.substring(0, PREFIX_LENGTH))
                .keyHash(hash(key))
                .role(request.role())
                .createdAt(calendar.now())
                .createdBy(actor)
                .build());
        auditService.record(companyId, AuditService.ENTITY_API_KEY, name, "CREATED", actor,
                "role " + apiKey.getRole() + ", key " + apiKey.getKeyPrefix() + "...");
        log.info("API key '{}' created in company {} by {}", name, companyId, actor);
        return new CreatedApiKeyResponse(key, ApiKeyResponse.from(apiKey));
    }

    @Transactional
    public ApiKey revoke(Long companyId, Long id, String actor) {
        ApiKey apiKey = apiKeyRepository.findByCompanyIdAndId(companyId, id)
                .orElseThrow(() -> new NotFoundException("No API key with id " + id));
        if (!apiKey.isActive()) {
            return apiKey;
        }
        apiKey.setRevokedAt(calendar.now());
        auditService.record(companyId, AuditService.ENTITY_API_KEY, apiKey.getName(), "REVOKED", actor,
                "key " + apiKey.getKeyPrefix() + "...");
        log.info("API key '{}' revoked in company {} by {}", apiKey.getName(), companyId, actor);
        return apiKey;
    }

    /** The program a key belongs to, or empty for a wrong or revoked key. */
    @Transactional
    public Optional<SignedInUser> authenticate(String key) {
        if (!key.startsWith(KEY_START)) {
            return Optional.empty();
        }
        Optional<ApiKey> found = apiKeyRepository.findByKeyHash(hash(key));
        if (found.isEmpty() || !found.get().isActive()) {
            return Optional.empty();
        }
        ApiKey apiKey = found.get();
        LocalDateTime now = calendar.now();
        if (apiKey.getLastUsedAt() == null || apiKey.getLastUsedAt().plusSeconds(LAST_USED_EVERY_SECONDS).isBefore(now)) {
            apiKey.setLastUsedAt(now);
        }
        Company company = companyRepository.findById(apiKey.getCompanyId())
                .orElseThrow(() -> new IllegalStateException("API key " + apiKey.getId() + " has no company"));
        return Optional.of(SignedInUser.program(apiKey, company));
    }

    static String hash(String key) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(key.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available in Java", e);
        }
    }

}
