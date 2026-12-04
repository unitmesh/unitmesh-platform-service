package io.unitmesh.platform.shared.api;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiMeta(
        String requestId,
        Instant timestamp,
        Integer page,
        Integer size,
        Long totalElements,
        Integer totalPages
) {
    public static ApiMeta of(String requestId) {
        return new ApiMeta(requestId, Instant.now(), null, null, null, null);
    }

    public static ApiMeta paginated(String requestId, int page, int size, long totalElements, int totalPages) {
        return new ApiMeta(requestId, Instant.now(), page, size, totalElements, totalPages);
    }
}
