package io.unitmesh.platform.shared.api;

import io.unitmesh.platform.shared.web.RequestIdHolder;
import org.springframework.data.domain.Page;

import java.util.List;
import java.util.Map;

public record ApiResponse<T>(
        boolean success,
        T data,
        ApiMeta meta,
        ApiError error
) {
    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, data, ApiMeta.of(RequestIdHolder.getOrGenerate()), null);
    }

    public static <T> ApiResponse<List<T>> page(Page<T> page) {
        ApiMeta meta = ApiMeta.paginated(
                RequestIdHolder.getOrGenerate(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages()
        );
        return new ApiResponse<>(true, page.getContent(), meta, null);
    }

    public static <T> ApiResponse<T> error(String code, String message) {
        return new ApiResponse<>(false, null, ApiMeta.of(RequestIdHolder.getOrGenerate()), ApiError.of(code, message));
    }

    public static <T> ApiResponse<T> error(String code, String message, Map<String, Object> details) {
        return new ApiResponse<>(false, null, ApiMeta.of(RequestIdHolder.getOrGenerate()), ApiError.of(code, message, details));
    }
}
