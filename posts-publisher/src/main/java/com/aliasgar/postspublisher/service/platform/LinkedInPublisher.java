package com.aliasgar.postspublisher.service.platform;

import com.aliasgar.postspublisher.config.PlatformsProperties;
import com.aliasgar.postspublisher.domain.Platform;
import com.aliasgar.postspublisher.exception.PublishException;
import com.aliasgar.postspublisher.util.MarkdownStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

@Service
public class LinkedInPublisher implements PlatformPublisher {

    private static final Logger log = LoggerFactory.getLogger(LinkedInPublisher.class);
    private static final String API_URL = "https://api.linkedin.com/rest/posts";

    private final PlatformsProperties props;
    private final RestClient restClient;

    public LinkedInPublisher(PlatformsProperties props, RestClient restClient) {
        this.props = props;
        this.restClient = restClient;
    }

    @Override
    public Platform platform() {
        return Platform.LINKEDIN;
    }

    @Override
    public String publish(String title, String markdownContent) throws PublishException {
        String token = props.getLinkedin().getAccessToken();
        String authorUrn = props.getLinkedin().getAuthorUrn();

        if (token.isBlank() || authorUrn.isBlank()) {
            throw new PublishException(
                    "LinkedIn credentials not configured (access-token and author-urn required)", 0, null);
        }

        String plainText = MarkdownStripper.toPlainText(markdownContent);

        Map<String, Object> payload = Map.of(
                "author", "urn:li:person:" + authorUrn,
                "commentary", plainText,
                "visibility", "PUBLIC",
                "distribution", Map.of(
                        "feedDistribution", "MAIN_FEED",
                        "targetEntities", java.util.List.of(),
                        "thirdPartyDistributionChannels", java.util.List.of()
                ),
                "lifecycleState", "PUBLISHED",
                "isReshareDisabledByAuthor", false
        );

        try {
            ResponseEntity<Void> response = restClient.post()
                    .uri(API_URL)
                    .header("Authorization", "Bearer " + token)
                    .header("LinkedIn-Version", props.getLinkedin().getVersion())
                    .header("X-Restli-Protocol-Version", "2.0.0")
                    .body(payload)
                    .retrieve()
                    .onStatus(
                            status -> !status.is2xxSuccessful(),
                            (req, resp) -> {
                                String body = new String(resp.getBody().readAllBytes(), StandardCharsets.UTF_8);
                                int code = resp.getStatusCode().value();
                                String msg = switch (code) {
                                    case 401 -> "LinkedIn access token invalid or expired. Re-generate at developer.linkedin.com. Detail: " + body;
                                    case 403 -> "LinkedIn app lacks w_member_social permission scope. Detail: " + body;
                                    case 429 -> "LinkedIn rate limit hit. Wait before retrying. Detail: " + body;
                                    default  -> "LinkedIn API error " + code + ": " + body;
                                };
                                throw new PublishException(msg, code, null);
                            }
                    )
                    .toBodilessEntity();

            String postUrn = response.getHeaders().getFirst("x-restli-id");
            log.info("LinkedIn post created: {}", postUrn);

            if (postUrn != null) {
                postFirstComment(token, authorUrn, postUrn);
            }

            return postUrn != null ? postUrn : "urn:unknown";

        } catch (PublishException e) {
            throw e;
        } catch (Exception e) {
            throw new PublishException("LinkedIn API call failed: " + e.getMessage(), 0, e);
        }
    }

    private void postFirstComment(String token, String authorUrn, String postUrn) {
        String topmateUrl = props.getLinkedin().getTopmateUrl();
        String gumroadUrl = props.getLinkedin().getGumroadUrl();

        if (topmateUrl.isBlank() && gumroadUrl.isBlank()) return;

        StringBuilder text = new StringBuilder();
        if (!topmateUrl.isBlank()) {
            text.append("📌 1:1 Sessions & Mock Interviews: ").append(topmateUrl);
        }
        if (!gumroadUrl.isBlank()) {
            if (!text.isEmpty()) text.append("\n");
            text.append("📚 Interview Prep Resources: ").append(gumroadUrl);
        }

        try {
            String encodedUrn = URLEncoder.encode(postUrn, StandardCharsets.UTF_8);
            Map<String, Object> payload = Map.of(
                    "actor",   "urn:li:person:" + authorUrn,
                    "message", Map.of("text", text.toString())
            );

            restClient.post()
                    .uri("https://api.linkedin.com/rest/socialActions/" + encodedUrn + "/comments")
                    .header("Authorization", "Bearer " + token)
                    .header("LinkedIn-Version", props.getLinkedin().getVersion())
                    .header("X-Restli-Protocol-Version", "2.0.0")
                    .body(payload)
                    .retrieve()
                    .toBodilessEntity();

            log.info("LinkedIn first comment posted on {}", postUrn);
        } catch (Exception e) {
            // Comment failure must not roll back the published post
            log.warn("Failed to post LinkedIn first comment on {}: {}", postUrn, e.getMessage());
        }
    }
}
