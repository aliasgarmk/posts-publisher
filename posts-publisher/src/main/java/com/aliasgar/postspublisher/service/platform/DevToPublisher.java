package com.aliasgar.postspublisher.service.platform;

import com.aliasgar.postspublisher.domain.Platform;
import com.aliasgar.postspublisher.exception.PublishException;
import org.springframework.stereotype.Service;

// Dev.to API consistently returns 403 for programmatic publishing.
// Publishing is manual: the dashboard's "Copy & Open" button copies the
// article to clipboard and opens the Dev.to editor.
@Service
public class DevToPublisher implements PlatformPublisher {

    @Override
    public Platform platform() {
        return Platform.DEVTO;
    }

    @Override
    public String publish(String title, String markdownContent) throws PublishException {
        return "CLIPBOARD_COPY";
    }
}
