package com.aliasgar.postspublisher.domain;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "post_publication",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_slug_platform",
                columnNames = {"post_slug", "platform"}
        )
)
public class PostPublication {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "post_slug", nullable = false, length = 255)
    private String postSlug;

    @Column(nullable = false, length = 30)
    private String platform;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PublicationStatus status;

    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    @Column(name = "platform_post_id", length = 500)
    private String platformPostId;

    @Column(name = "error_message", length = 2000)
    private String errorMessage;

    protected PostPublication() {}

    public PostPublication(String postSlug, String platform) {
        this.postSlug = postSlug;
        this.platform = platform;
        this.status   = PublicationStatus.PENDING;
    }

    public Long getId()                    { return id; }
    public String getPostSlug()            { return postSlug; }
    public String getPlatform()            { return platform; }
    public PublicationStatus getStatus()   { return status; }
    public LocalDateTime getPublishedAt()  { return publishedAt; }
    public String getPlatformPostId()      { return platformPostId; }
    public String getErrorMessage()        { return errorMessage; }

    public void setStatus(PublicationStatus status)         { this.status = status; }
    public void setPublishedAt(LocalDateTime publishedAt)   { this.publishedAt = publishedAt; }
    public void setPlatformPostId(String platformPostId)    { this.platformPostId = platformPostId; }
    public void setErrorMessage(String errorMessage)        { this.errorMessage = errorMessage; }
}
