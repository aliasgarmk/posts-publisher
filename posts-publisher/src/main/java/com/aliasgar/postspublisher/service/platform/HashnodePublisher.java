package com.aliasgar.postspublisher.service.platform;

import com.aliasgar.postspublisher.domain.Platform;
import com.aliasgar.postspublisher.exception.PublishException;
import org.springframework.stereotype.Service;

// Hashnode moved their publishing API behind a paywall.
// Publishing is manual: the dashboard's "Copy & Open" button copies the
// article to clipboard and opens the Hashnode editor.
@Service
public class HashnodePublisher implements PlatformPublisher {

    @Override
    public Platform platform() {
        return Platform.HASHNODE;
    }

    @Override
    public String publish(String title, String markdownContent) throws PublishException {
        return "CLIPBOARD_COPY";
    }
}
