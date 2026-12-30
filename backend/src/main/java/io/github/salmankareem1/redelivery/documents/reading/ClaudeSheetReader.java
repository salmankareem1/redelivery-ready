package io.github.salmankareem1.redelivery.documents.reading;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonSchemaLocalValidation;
import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.CredentialResolutionException;
import com.anthropic.errors.NoCredentialsException;
import com.anthropic.errors.PermissionDeniedException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.errors.UnauthorizedException;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaBase64ImageSource;
import com.anthropic.models.beta.messages.BetaBase64PdfSource;
import com.anthropic.models.beta.messages.BetaContentBlock;
import com.anthropic.models.beta.messages.BetaContentBlockParam;
import com.anthropic.models.beta.messages.BetaImageBlockParam;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaRequestDocumentBlock;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.MessageCreateParams;
import io.github.salmankareem1.redelivery.documents.DocumentStorage.FileKind;
import java.util.Base64;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Reads a status sheet with Claude through the official Anthropic Java SDK: the file goes in as a PDF document or an
 * image, and the answer is constrained to the {@link ExtractedSheet} JSON schema. Server-side refusal fallbacks are
 * on: if Anthropic's safety filter declines the request, it is retried on the fallback model Anthropic picks.
 * Credentials come from {@code ant auth login} or {@code ANTHROPIC_API_KEY}; they are never in the repository.
 */
public class ClaudeSheetReader implements SheetReader {

    static final long MAX_TOKENS = 16_000L;
    private static final String INSTRUCTION = "Transcribe this LLP status sheet.";

    private final String model;
    private final BetaOutputConfig.Effort effort;
    private volatile AnthropicClient client;

    public ClaudeSheetReader(String model, String effort) {
        this.model = model;
        this.effort = BetaOutputConfig.Effort.of(effort);
    }

    @Override
    public String model() {
        return model;
    }

    @Override
    public String effort() {
        return effort.toString();
    }

    @Override
    public Result read(byte[] file, FileKind kind) throws SheetReadingException {
        BetaMessage message;
        try {
            message = client().beta().messages().create(params(file, kind));
        } catch (NoCredentialsException | CredentialResolutionException e) {
            throw new SheetReadingException("No Anthropic credentials found: run `ant auth login` or set "
                    + "ANTHROPIC_API_KEY, then try again", null, e);
        } catch (UnauthorizedException | PermissionDeniedException e) {
            throw new SheetReadingException("The Anthropic credentials were rejected (" + e.statusCode() + ")", null, e);
        } catch (RateLimitException e) {
            throw new SheetReadingException("Anthropic rate limit reached; try again later", null, e);
        } catch (AnthropicServiceException e) {
            throw new SheetReadingException("The Anthropic API returned an error (" + e.statusCode() + ")", null, e);
        } catch (AnthropicIoException e) {
            throw new SheetReadingException("Could not reach the Anthropic API", null, e);
        } catch (AnthropicException e) {
            throw new SheetReadingException("Reading failed: " + e.getMessage(), null, e);
        }

        String text = message.content().stream()
                .filter(BetaContentBlock::isText)
                .map(block -> block.asText().text())
                .collect(Collectors.joining());
        String stop = message.stopReason().map(Object::toString).orElse(null);
        Result result = new Result(text.isBlank() ? null : text, stop,
                (int) message.usage().inputTokens(), (int) message.usage().outputTokens());

        BetaStopReason reason = message.stopReason().orElse(null);
        if (BetaStopReason.REFUSAL.equals(reason)) {
            throw new SheetReadingException("The model declined to read this document", result, null);
        }
        if (BetaStopReason.MAX_TOKENS.equals(reason)) {
            throw new SheetReadingException("The answer was cut off before it was complete", result, null);
        }
        if (!BetaStopReason.END_TURN.equals(reason)) {
            throw new SheetReadingException("The model stopped unexpectedly (" + stop + ")", result, null);
        }
        if (result.rawOutput() == null) {
            throw new SheetReadingException("The model returned no text", result, null);
        }
        return result;
    }

    /** The request, built without any network call so it can be checked in tests. */
    MessageCreateParams params(byte[] file, FileKind kind) {
        String data = Base64.getEncoder().encodeToString(file);
        BetaContentBlockParam content = switch (kind) {
            case PDF -> BetaContentBlockParam.ofDocument(BetaRequestDocumentBlock.builder()
                    .source(BetaBase64PdfSource.builder().data(data).build())
                    .build());
            case JPEG, PNG -> BetaContentBlockParam.ofImage(BetaImageBlockParam.builder()
                    .source(BetaBase64ImageSource.builder()
                            .data(data)
                            .mediaType(kind == FileKind.JPEG ? BetaBase64ImageSource.MediaType.IMAGE_JPEG
                                    : BetaBase64ImageSource.MediaType.IMAGE_PNG)
                            .build())
                    .build());
        };
        return MessageCreateParams.builder()
                .model(model)
                .maxTokens(MAX_TOKENS)
                .system(ReadingPrompt.text())
                .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
                .fallbacksDefault()
                .addUserMessageOfContentBlockParams(List.of(content, BetaContentBlockParam.ofText(INSTRUCTION)))
                .outputConfig(ExtractedSheet.class, effort, JsonSchemaLocalValidation.YES)
                .build()
                .rawParams();
    }

    /** Created on first use, so the application starts without credentials. */
    private AnthropicClient client() {
        AnthropicClient c = client;
        if (c == null) {
            synchronized (this) {
                c = client;
                if (c == null) {
                    c = AnthropicOkHttpClient.fromEnv();
                    client = c;
                }
            }
        }
        return c;
    }
}
