package com.aliasgar.postspublisher.util;

public final class MarkdownStripper {

    private MarkdownStripper() {}

    public static String toPlainText(String markdown) {
        if (markdown == null) return "";
        return markdown
            // Structural elements first — strip block-level before inline
            .replaceAll("(?m)^#{1,6}\\s+", "")            // ## Heading → Heading
            .replaceAll("(?m)^[-*]\\s+", "- ")             // normalise bullet markers
            .replaceAll("(?m)^---+$", "")                  // horizontal rules
            // Inline formatting — bold before italic to avoid partial matches on **
            .replaceAll("\\*\\*(.+?)\\*\\*", "$1")         // **bold** → bold
            .replaceAll("\\*(.+?)\\*", "$1")                // *italic* → italic
            .replaceAll("`(.+?)`", "$1")                    // `code` → code
            .replaceAll("\\[([^]]+)]\\([^)]+\\)", "$1")    // [text](url) → text
            // Cleanup
            .replaceAll("\n{3,}", "\n\n")                   // collapse excess blank lines
            .trim();
    }
}
