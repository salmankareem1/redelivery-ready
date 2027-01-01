package io.github.salmankareem1.redelivery.documents.review;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * A person's decision on a sheet read by AI. The note is optional to accept and required to reject.
 * There is no sign-in yet, so the name is typed in.
 *
 * @param checkedLineIds the flagged lines the reviewer has compared with the document (needed to accept)
 */
public record SheetReviewRequest(
        @NotBlank @Size(max = 255) String reviewedBy,
        @Size(max = 2000) String note,
        List<Long> checkedLineIds) {
}
