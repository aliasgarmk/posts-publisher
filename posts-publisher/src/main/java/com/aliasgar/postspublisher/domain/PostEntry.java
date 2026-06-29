package com.aliasgar.postspublisher.domain;

import java.time.LocalDate;

public record PostEntry(
        int number,
        String topic,
        LocalDate assignedDate,
        boolean promo,
        String linkedInFile,
        String articleFile,
        String slug
) {}
