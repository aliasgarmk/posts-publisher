package com.aliasgar.postspublisher.service;

import com.aliasgar.postspublisher.domain.PostPublication;
import com.aliasgar.postspublisher.domain.PublicationStatus;
import com.aliasgar.postspublisher.repository.PostPublicationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

@Service
public class PublicationStatusService {

    private final PostPublicationRepository repository;

    public PublicationStatusService(PostPublicationRepository repository) {
        this.repository = repository;
    }

    /**
     * Creates or updates a record to PUBLISHING status, then commits.
     * Returns the existing record unchanged if already PUBLISHED (idempotency guard).
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public PostPublication initRecord(String slug, String platform) {
        Optional<PostPublication> existing =
                repository.findByPostSlugAndPlatform(slug, platform);

        if (existing.isPresent()
                && existing.get().getStatus() == PublicationStatus.PUBLISHED) {
            return existing.get();
        }

        PostPublication record = existing.orElseGet(() -> new PostPublication(slug, platform));
        record.setStatus(PublicationStatus.PUBLISHING);
        return repository.save(record);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markPublished(Long id, String platformPostId) {
        PostPublication record = repository.findById(id).orElseThrow();
        record.setStatus(PublicationStatus.PUBLISHED);
        record.setPlatformPostId(platformPostId);
        record.setPublishedAt(LocalDateTime.now());
        record.setErrorMessage(null);
        repository.save(record);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markFailed(Long id, String errorMessage) {
        PostPublication record = repository.findById(id).orElseThrow();
        record.setStatus(PublicationStatus.FAILED);
        record.setErrorMessage(truncate(errorMessage, 2000));
        repository.save(record);
    }

    private String truncate(String s, int max) {
        return (s != null && s.length() > max) ? s.substring(0, max) : s;
    }
}
