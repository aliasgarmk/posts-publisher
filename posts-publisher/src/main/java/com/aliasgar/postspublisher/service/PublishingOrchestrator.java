package com.aliasgar.postspublisher.service;

import com.aliasgar.postspublisher.domain.Platform;
import com.aliasgar.postspublisher.domain.PostEntry;
import com.aliasgar.postspublisher.domain.PostPublication;
import com.aliasgar.postspublisher.domain.PublicationStatus;
import com.aliasgar.postspublisher.dto.PublishResult;
import com.aliasgar.postspublisher.exception.ContentReadException;
import com.aliasgar.postspublisher.exception.PublishException;
import com.aliasgar.postspublisher.service.platform.PlatformPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

// NOT @Transactional — no DB connection held during HTTP I/O
@Service
public class PublishingOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(PublishingOrchestrator.class);

    private final Map<Platform, PlatformPublisher> publishers;
    private final ContentService contentService;
    private final PublicationStatusService statusService;

    public PublishingOrchestrator(List<PlatformPublisher> publisherList,
                                  ContentService contentService,
                                  PublicationStatusService statusService) {
        this.publishers = publisherList.stream()
                .collect(Collectors.toMap(PlatformPublisher::platform, p -> p));
        this.contentService = contentService;
        this.statusService  = statusService;
    }

    public PublishResult publish(PostEntry entry, Platform platform) {

        // Step 1: DB write (PUBLISHING) — own transaction, commits before HTTP
        PostPublication record = statusService.initRecord(entry.slug(), platform.name());

        if (record.getStatus() == PublicationStatus.PUBLISHED) {
            log.info("Skipping {}/{} — already published at {}", entry.slug(), platform, record.getPublishedAt());
            return PublishResult.alreadyPublished(record.getPlatformPostId());
        }

        // Step 2: Read content file — no DB transaction open
        String content;
        try {
            content = contentService.getContent(entry, platform);
        } catch (ContentReadException e) {
            log.error("Cannot read content for {}/{}: {}", entry.slug(), platform, e.getMessage());
            statusService.markFailed(record.getId(), e.getMessage());
            return PublishResult.failed(e.getMessage());
        }

        String title = contentService.getTitle(entry);

        // Step 3: HTTP call — no open DB connection
        try {
            String platformPostId = publishers.get(platform).publish(title, content);

            // Step 4a: DB write (PUBLISHED) — own transaction, commits immediately
            statusService.markPublished(record.getId(), platformPostId);
            log.info("Published {}/{}: {}", entry.slug(), platform, platformPostId);
            return PublishResult.success(platformPostId);

        } catch (PublishException e) {
            // Step 4b: DB write (FAILED) — own transaction, commits immediately
            log.error("Failed to publish {}/{}: {}", entry.slug(), platform, e.getMessage());
            statusService.markFailed(record.getId(), e.getMessage());
            return PublishResult.failed(e.getMessage());
        }
    }
}
