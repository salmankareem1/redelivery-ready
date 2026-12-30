package io.github.salmankareem1.redelivery.findings;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * A reviewer's decision on a finding. The note is optional to confirm and required to dismiss.
 * There is no sign-in yet, so the reviewer's name is typed in;
 * once sign-in exists it must come from the signed-in user instead.
 */
public record ReviewRequest(
        @NotBlank @Size(max = 255) String reviewedBy,
        @Size(max = 255) String reviewerRole,
        @Size(max = 2000) String note) {
}
