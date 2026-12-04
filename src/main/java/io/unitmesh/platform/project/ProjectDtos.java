package io.unitmesh.platform.project;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

public final class ProjectDtos {

    private ProjectDtos() {
    }

    public record CreateProjectRequest(
            @NotBlank(message = "Project name is required")
            @Size(min = 2, max = 120, message = "Project name must be between 2 and 120 characters")
            String name,

            @NotBlank(message = "Project slug is required")
            @Pattern(
                    regexp = "^[a-z0-9](?:[a-z0-9-]{0,98}[a-z0-9])?$",
                    message = "Slug must be lowercase alphanumeric with optional hyphens"
            )
            @Size(min = 2, max = 100, message = "Slug must be between 2 and 100 characters")
            String slug,

            @Size(max = 500, message = "Description must be at most 500 characters")
            String description
    ) {
    }

    public record UpdateProjectRequest(
            @Size(min = 2, max = 120, message = "Project name must be between 2 and 120 characters")
            String name,

            @Size(max = 500, message = "Description must be at most 500 characters")
            String description,

            ProjectStatus status
    ) {
    }

    public record UpdatePermissionsRequest(
            @NotEmpty(message = "At least one permission scope is required")
            List<String> scopes
    ) {
    }

    public record ProjectResponse(
            String id,
            String ownerUserId,
            String name,
            String slug,
            String description,
            ProjectStatus status,
            List<String> permissions,
            Instant createdAt,
            Instant updatedAt
    ) {
        public static ProjectResponse from(Project project, List<String> permissions) {
            return new ProjectResponse(
                    project.getId(),
                    project.getOwnerUserId(),
                    project.getName(),
                    project.getSlug(),
                    project.getDescription(),
                    project.getStatus(),
                    permissions,
                    project.getCreatedAt(),
                    project.getUpdatedAt()
            );
        }
    }
}
