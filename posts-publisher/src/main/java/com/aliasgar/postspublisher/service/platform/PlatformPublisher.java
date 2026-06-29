package com.aliasgar.postspublisher.service.platform;

import com.aliasgar.postspublisher.domain.Platform;
import com.aliasgar.postspublisher.exception.PublishException;

public interface PlatformPublisher {

    Platform platform();

    /**
     * Publishes content to the platform.
     * Implementations must NOT open or hold any DB transactions.
     *
     * @return the public URL or platform-specific ID of the published post
     * @throws PublishException if the API call fails
     */
    String publish(String title, String markdownContent) throws PublishException;
}
