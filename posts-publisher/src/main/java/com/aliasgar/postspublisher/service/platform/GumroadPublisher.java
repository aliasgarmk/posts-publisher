package com.aliasgar.postspublisher.service.platform;

import com.aliasgar.postspublisher.domain.Platform;
import com.aliasgar.postspublisher.exception.PublishException;
import org.springframework.stereotype.Service;

// Gumroad has no public email-posting API.
// The dashboard's "Copy & Open" button copies the article and opens the
// Gumroad post composer so the user can paste and send to their audience.
@Service
public class GumroadPublisher implements PlatformPublisher {

    @Override
    public Platform platform() {
        return Platform.GUMROAD;
    }

    @Override
    public String publish(String title, String markdownContent) throws PublishException {
        return "CLIPBOARD_COPY";
    }
}
