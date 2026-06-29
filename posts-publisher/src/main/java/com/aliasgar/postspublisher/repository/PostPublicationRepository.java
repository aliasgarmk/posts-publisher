package com.aliasgar.postspublisher.repository;

import com.aliasgar.postspublisher.domain.PostPublication;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PostPublicationRepository extends JpaRepository<PostPublication, Long> {

    Optional<PostPublication> findByPostSlugAndPlatform(String postSlug, String platform);

    List<PostPublication> findByPostSlug(String postSlug);

    void deleteByPostSlugAndPlatform(String postSlug, String platform);
}
