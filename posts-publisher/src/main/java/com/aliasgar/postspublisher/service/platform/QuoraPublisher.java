package com.aliasgar.postspublisher.service.platform;

import com.aliasgar.postspublisher.domain.Platform;
import com.aliasgar.postspublisher.exception.PublishException;
import org.springframework.stereotype.Service;

@Service
public class QuoraPublisher implements PlatformPublisher {

    @Override
    public Platform platform() {
        return Platform.QUORA;
    }

    @Override
    public String publish(String title, String markdownContent) throws PublishException {
        // Quora has no public posting API.
        // The dashboard's "Copy" button handles clipboard via client-side JS.
        // This method is called after the user clicks Copy — we record it as done.
        return "CLIPBOARD_COPY";
    }
}
