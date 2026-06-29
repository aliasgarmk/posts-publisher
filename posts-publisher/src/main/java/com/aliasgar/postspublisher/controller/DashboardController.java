package com.aliasgar.postspublisher.controller;

import com.aliasgar.postspublisher.domain.Platform;
import com.aliasgar.postspublisher.domain.PostEntry;
import com.aliasgar.postspublisher.domain.PostPublication;
import com.aliasgar.postspublisher.domain.PublicationStatus;
import com.aliasgar.postspublisher.dto.PostRow;
import com.aliasgar.postspublisher.dto.PublishResult;
import com.aliasgar.postspublisher.exception.TrackerParseException;
import com.aliasgar.postspublisher.repository.PostPublicationRepository;
import com.aliasgar.postspublisher.service.ContentService;
import com.aliasgar.postspublisher.service.PublishingOrchestrator;
import com.aliasgar.postspublisher.service.TrackerService;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Controller
public class DashboardController {

    private final TrackerService trackerService;
    private final PublishingOrchestrator orchestrator;
    private final ContentService contentService;
    private final PostPublicationRepository repository;

    public DashboardController(TrackerService trackerService,
                               PublishingOrchestrator orchestrator,
                               ContentService contentService,
                               PostPublicationRepository repository) {
        this.trackerService = trackerService;
        this.orchestrator   = orchestrator;
        this.contentService = contentService;
        this.repository     = repository;
    }

    @GetMapping("/")
    public String dashboard(Model model) {
        model.addAttribute("today", LocalDate.now());

        try {
            List<PostEntry> entries = trackerService.loadEntries();

            // Single query — group by slug then by platform string
            Map<String, Map<String, PostPublication>> pubMap = repository.findAll().stream()
                    .collect(Collectors.groupingBy(
                            PostPublication::getPostSlug,
                            Collectors.toMap(PostPublication::getPlatform, p -> p)
                    ));

            LocalDate today = LocalDate.now();

            List<PostRow> rows = entries.stream().map(entry -> {
                Map<String, PostPublication> byPlatform =
                        pubMap.getOrDefault(entry.slug(), Map.of());
                return new PostRow(
                        entry,
                        byPlatform.get(Platform.LINKEDIN.name()),
                        byPlatform.get(Platform.HASHNODE.name()),
                        byPlatform.get(Platform.DEVTO.name()),
                        byPlatform.get(Platform.MEDIUM.name()),
                        byPlatform.get(Platform.QUORA.name()),
                        byPlatform.get(Platform.GUMROAD.name()),
                        entry.assignedDate().equals(today)
                );
            }).toList();

            model.addAttribute("rows", rows);
            model.addAttribute("todayCount",
                    rows.stream().filter(PostRow::today).count());
            model.addAttribute("promoCount",
                    rows.stream().filter(r -> r.entry().promo()).count());

        } catch (TrackerParseException e) {
            model.addAttribute("errorMessage", e.getMessage());
        }

        return "dashboard";
    }

    @PostMapping("/publish/{slug}/{platform}")
    public String publish(@PathVariable String slug,
                          @PathVariable String platform,
                          RedirectAttributes ra) {
        PostEntry entry = trackerService.findBySlug(slug)
                .orElseThrow(() -> new IllegalArgumentException("Unknown slug: " + slug));

        Platform p = Platform.valueOf(platform);
        PublishResult result = orchestrator.publish(entry, p);

        if (result.status() == PublicationStatus.PUBLISHED) {
            ra.addFlashAttribute("flashSuccess",
                    "Successfully posted to " + platform + ".");
        } else {
            ra.addFlashAttribute("flashError",
                    "Failed to post to " + platform + ": " + result.errorMessage());
        }

        return "redirect:/";
    }

    @PostMapping("/reset/{slug}/{platform}")
    @org.springframework.transaction.annotation.Transactional
    public String reset(@PathVariable String slug,
                        @PathVariable String platform,
                        RedirectAttributes ra) {
        repository.deleteByPostSlugAndPlatform(slug, platform);
        ra.addFlashAttribute("flashSuccess", platform + " status reset for \"" + slug + "\".");
        return "redirect:/";
    }

    @GetMapping(value = "/content/{slug}/quora", produces = MediaType.TEXT_PLAIN_VALUE)
    @ResponseBody
    public String quoraContent(@PathVariable String slug) {
        PostEntry entry = trackerService.findBySlug(slug)
                .orElseThrow(() -> new IllegalArgumentException("Unknown slug: " + slug));
        return contentService.getContent(entry, Platform.QUORA);
    }

    @GetMapping(value = "/content/{slug}/medium", produces = MediaType.TEXT_PLAIN_VALUE)
    @ResponseBody
    public String mediumContent(@PathVariable String slug) {
        PostEntry entry = trackerService.findBySlug(slug)
                .orElseThrow(() -> new IllegalArgumentException("Unknown slug: " + slug));
        return contentService.getContent(entry, Platform.MEDIUM);
    }

    @GetMapping(value = "/content/{slug}/devto", produces = MediaType.TEXT_PLAIN_VALUE)
    @ResponseBody
    public String devtoContent(@PathVariable String slug) {
        PostEntry entry = trackerService.findBySlug(slug)
                .orElseThrow(() -> new IllegalArgumentException("Unknown slug: " + slug));
        return contentService.getContent(entry, Platform.DEVTO);
    }

    @GetMapping(value = "/content/{slug}/hashnode", produces = MediaType.TEXT_PLAIN_VALUE)
    @ResponseBody
    public String hashnodeContent(@PathVariable String slug) {
        PostEntry entry = trackerService.findBySlug(slug)
                .orElseThrow(() -> new IllegalArgumentException("Unknown slug: " + slug));
        return contentService.getContent(entry, Platform.HASHNODE);
    }

    @GetMapping(value = "/content/{slug}/gumroad", produces = MediaType.TEXT_PLAIN_VALUE)
    @ResponseBody
    public String gumroadContent(@PathVariable String slug) {
        PostEntry entry = trackerService.findBySlug(slug)
                .orElseThrow(() -> new IllegalArgumentException("Unknown slug: " + slug));
        return contentService.getContent(entry, Platform.GUMROAD);
    }
}
