package com.aliasgar.postspublisher.dto;

import com.aliasgar.postspublisher.domain.PostEntry;
import com.aliasgar.postspublisher.domain.PostPublication;

public record PostRow(
        PostEntry entry,
        PostPublication linkedin,
        PostPublication hashnode,
        PostPublication devto,
        PostPublication medium,
        PostPublication quora,
        PostPublication gumroad,
        boolean today
) {}
