package com.aliasgar.postspublisher.dto;

import com.aliasgar.postspublisher.domain.PublicationStatus;

public record PublishResult(
        PublicationStatus status,
        String platformPostId,
        String errorMessage
) {
    public static PublishResult success(String postId) {
        return new PublishResult(PublicationStatus.PUBLISHED, postId, null);
    }

    public static PublishResult failed(String error) {
        return new PublishResult(PublicationStatus.FAILED, null, error);
    }

    public static PublishResult alreadyPublished(String postId) {
        return new PublishResult(PublicationStatus.PUBLISHED, postId, null);
    }
}
