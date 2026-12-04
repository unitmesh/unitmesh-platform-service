package io.unitmesh.platform.admin;

import io.unitmesh.platform.project.ProjectStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class AdminDtos {

    private AdminDtos() {
    }

    public record UpdateProjectStatusRequest(
            @NotNull(message = "status is required")
            ProjectStatus status,

            @Size(max = 500, message = "reason must be at most 500 characters")
            String reason
    ) {
    }
}
