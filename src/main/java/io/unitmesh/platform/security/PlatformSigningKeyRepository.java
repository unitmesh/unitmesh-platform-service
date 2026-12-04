package io.unitmesh.platform.security;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PlatformSigningKeyRepository extends JpaRepository<PlatformSigningKey, String> {

    Optional<PlatformSigningKey> findFirstByStatusOrderByCreatedAtDesc(SigningKeyStatus status);

    List<PlatformSigningKey> findByStatusInOrderByCreatedAtDesc(Collection<SigningKeyStatus> statuses);
}
