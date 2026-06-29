package com.aliasgar.postspublisher.service.platform;

import com.aliasgar.postspublisher.domain.Platform;
import com.aliasgar.postspublisher.exception.PublishException;
import org.springframework.stereotype.Service;

// Medium dropped their public API. Publishing is manual: the dashboard's
// "Copy & Open" button copies the article to clipboard and opens the Medium
// editor. This method records the copy action in the DB.
@Service
public class MediumPublisher implements PlatformPublisher {

    @Override
    public Platform platform() {
        return Platform.MEDIUM;
    }

    @Override
    public String publish(String title, String markdownContent) throws PublishException {
        return "CLIPBOARD_COPY";
    }
}
