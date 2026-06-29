package com.aliasgar.postspublisher.service;

import com.aliasgar.postspublisher.config.PostsProperties;
import com.aliasgar.postspublisher.domain.Platform;
import com.aliasgar.postspublisher.domain.PostEntry;
import com.aliasgar.postspublisher.exception.ContentReadException;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

@Service
public class ContentService {

    private final PostsProperties props;

    public ContentService(PostsProperties props) {
        this.props = props;
    }

    public String getContent(PostEntry entry, Platform platform) {
        String filename = (platform == Platform.LINKEDIN)
                ? entry.linkedInFile()
                : entry.articleFile();

        Path filePath = Paths.get(props.getContentDir()).resolve(filename);
        if (!Files.exists(filePath)) {
            throw new ContentReadException("Content file not found: " + filePath.toAbsolutePath());
        }

        try {
            return Files.readString(filePath, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new ContentReadException(
                    "Cannot read content file " + filePath.toAbsolutePath() + ": " + e.getMessage(), e);
        }
    }

    public String getTitle(PostEntry entry) {
        return entry.topic();
    }
}
