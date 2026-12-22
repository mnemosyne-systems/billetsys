/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.util;

import ai.mnemosyne_systems.model.Attachment;
import io.quarkus.runtime.annotations.RegisterForReflection;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class StackTraceExtractor {

    private static final int MAX_TEXT_ATTACHMENT_BYTES = 2 * 1024 * 1024;
    private static final Set<String> TEXT_EXTENSIONS = Set.of("txt", "log", "md", "trace", "stack", "out", "err",
            "json", "xml", "csv");

    private static final Pattern LOG_PREFIX_PATTERN = Pattern.compile(
            "^(?:\\d{4}-\\d{2}-\\d{2}[T ]\\d{2}:\\d{2}:\\d{2}(?:[.,]\\d+)?(?:Z|[+-]\\d{2}:?\\d{2})?\\s+(?:(?:ERROR|WARN|WARNING|INFO|DEBUG|TRACE|FATAL|SEVERE)\\s+)?(?:\\[[^\\]]+\\]\\s+)?|\\[?\\d{2}:\\d{2}:\\d{2}(?:[.,]\\d+)?\\]?\\s+(?:(?:ERROR|WARN|WARNING|INFO|DEBUG|TRACE|FATAL|SEVERE)\\s+)?(?:\\[[^\\]]+\\]\\s+)?)");

    private static final Pattern CODE_FENCE_PATTERN = Pattern.compile("^\\s*```.*$");
    private static final Pattern AT_FRAME_PATTERN = Pattern.compile(
            "^\\s*at\\s+(?:async\\s+)?(?:[a-zA-Z0-9_$.<>+/\\[\\]`,-]+\\s*\\([^)]*\\)(?:\\s+in\\s+.+:\\s*line\\s+\\d+)?|(?:https?://|file://|node:|internal/|[/\\\\]|[A-Za-z]:[/\\\\]|[^\\s():]+:)[^\\s)]*:\\d+(?::\\d+)?)\\s*$");
    private static final Pattern AT_CONTINUATION_PATTERN = Pattern
            .compile("^\\s*(?:Caused by:|Suppressed:|\\.\\.\\.\\s+\\d+\\s+more\\b).*$");
    private static final Pattern EXCEPTION_HEADER_PATTERN = Pattern.compile(
            "^(?:Exception in thread \"[^\"]*\"\\s+.*|(?:[a-zA-Z0-9_$.]+\\.)?[A-Z][a-zA-Z0-9_$]*(?:Exception|Error|Throwable|Fault|Failure)(?::.*)?|(?:Error|TypeError|ReferenceError|RangeError|SyntaxError|URIError|EvalError|AggregateError|UnhandledPromiseRejection)(?::.*)?)$");

    private static final Pattern PYTHON_TRACEBACK_START = Pattern
            .compile("^\\s*Traceback \\(most recent call last\\):\\s*$");
    private static final Pattern PYTHON_FILE_FRAME = Pattern
            .compile("^\\s*File \"[^\"]+\", line \\d+(?:, in .*)?\\s*$");
    private static final Pattern PYTHON_ERROR_LINE = Pattern
            .compile("^[a-zA-Z_][a-zA-Z0-9_.]*(?:Error|Exception|Warning|Exit|Interrupt)(?::.*)?\\s*$");

    private static final Pattern GO_HEADER_PATTERN = Pattern
            .compile("^\\s*(?:panic:.*|goroutine\\s+\\d+\\s+\\[[^\\]]+\\]:)\\s*$");
    private static final Pattern GO_FILE_LINE_PATTERN = Pattern
            .compile("^\\s*\\S+\\.go:\\d+(?:\\s+\\+0x[0-9a-fA-F]+)?\\s*$");

    private static final Pattern THREAD_NAME_PATTERN = Pattern.compile("^Exception in thread \"[^\"]*\"\\s*");
    private static final Pattern OBJECT_HASH_PATTERN = Pattern.compile("@[0-9a-fA-F]{4,}\\b");
    private static final Pattern HEX_ADDRESS_PATTERN = Pattern.compile("\\b0x[0-9a-fA-F]{4,}\\b");
    private static final Pattern WHITESPACE_PATTERN = Pattern.compile("[ \\t]+");

    private StackTraceExtractor() {
    }

    public static List<ExtractedStackTrace> extract(String messageBody, List<Attachment> attachments) {
        Map<String, ExtractedStackTrace> uniqueByFingerprint = new LinkedHashMap<>();
        collectFromText(messageBody, uniqueByFingerprint);
        if (attachments != null) {
            for (Attachment attachment : attachments) {
                String text = readAttachmentAsText(attachment);
                if (text != null) {
                    collectFromText(text, uniqueByFingerprint);
                }
            }
        }
        return List.copyOf(uniqueByFingerprint.values());
    }

    public static String readAttachmentAsText(Attachment attachment) {
        if (attachment == null || attachment.data == null || attachment.data.length == 0
                || attachment.data.length > MAX_TEXT_ATTACHMENT_BYTES) {
            return null;
        }
        String mimeType = attachment.mimeType == null ? "" : attachment.mimeType.trim().toLowerCase(Locale.ROOT);
        if (mimeType.startsWith("image/") || mimeType.startsWith("video/") || mimeType.startsWith("audio/")
                || "application/pdf".equals(mimeType) || "application/zip".equals(mimeType)
                || "application/gzip".equals(mimeType)) {
            return null;
        }
        boolean explicitText = mimeType.startsWith("text/") || "application/json".equals(mimeType)
                || "application/xml".equals(mimeType) || hasTextExtension(attachment.name);
        int probeLength = Math.min(attachment.data.length, 8192);
        for (int i = 0; i < probeLength; i++) {
            if (attachment.data[i] == 0) {
                return null;
            }
        }
        if (!explicitText) {
            for (byte b : attachment.data) {
                if (b == 0) {
                    return null;
                }
            }
        }
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            return decoder.decode(ByteBuffer.wrap(attachment.data)).toString();
        } catch (CharacterCodingException ex) {
            return null;
        }
    }

    private static boolean hasTextExtension(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return false;
        }
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) {
            return false;
        }
        return TEXT_EXTENSIONS.contains(fileName.substring(dot + 1).toLowerCase(Locale.ROOT));
    }

    private static void collectFromText(String text, Map<String, ExtractedStackTrace> sink) {
        if (text == null || text.isBlank()) {
            return;
        }
        String normalizedNewlines = text.replace("\r\n", "\n").replace('\r', '\n');
        String[] rawLines = normalizedNewlines.split("\n", -1);
        List<String> lines = new ArrayList<>(rawLines.length);
        for (String line : rawLines) {
            if (CODE_FENCE_PATTERN.matcher(line).matches()) {
                lines.add("");
            } else {
                lines.add(stripLogPrefix(line));
            }
        }

        int i = 0;
        while (i < lines.size()) {
            String line = lines.get(i);

            if (PYTHON_TRACEBACK_START.matcher(line).matches()) {
                int end = scanPythonTraceback(lines, i);
                if (end > i) {
                    registerBlock(lines, i, end, sink);
                    i = end;
                    continue;
                }
            }

            if (GO_HEADER_PATTERN.matcher(line).matches()) {
                int end = scanGoTrace(lines, i);
                if (end > i) {
                    registerBlock(lines, i, end, sink);
                    i = end;
                    continue;
                }
            }

            if (AT_FRAME_PATTERN.matcher(line).matches()) {
                int start = i;
                if (i > 0 && EXCEPTION_HEADER_PATTERN.matcher(lines.get(i - 1).trim()).matches()) {
                    start = i - 1;
                }
                TraceScanResult scan = scanAtTrace(lines, i);
                if (scan.frameCount() >= 2) {
                    registerBlock(lines, start, scan.endIndex(), sink);
                    i = scan.endIndex();
                    continue;
                }
            }

            i++;
        }
    }

    private static int scanPythonTraceback(List<String> lines, int start) {
        int i = start + 1;
        int frameCount = 0;
        while (i < lines.size()) {
            String current = lines.get(i);
            if (PYTHON_FILE_FRAME.matcher(current).matches()) {
                frameCount++;
                i++;
                if (i < lines.size() && !PYTHON_FILE_FRAME.matcher(lines.get(i)).matches()
                        && !PYTHON_ERROR_LINE.matcher(lines.get(i).trim()).matches() && !lines.get(i).isBlank()
                        && lines.get(i).startsWith(" ")) {
                    i++;
                }
                continue;
            }
            if (frameCount >= 1 && PYTHON_ERROR_LINE.matcher(current.trim()).matches()) {
                i++;
            }
            break;
        }
        return frameCount >= 2 || (frameCount >= 1 && i > start + 2) ? i : start;
    }

    private static int scanGoTrace(List<String> lines, int start) {
        int i = start + 1;
        int fileLines = 0;
        while (i < lines.size()) {
            String current = lines.get(i);
            if (current.isBlank()) {
                if (i + 1 < lines.size() && GO_HEADER_PATTERN.matcher(lines.get(i + 1)).matches() && fileLines >= 2) {
                    i++;
                    continue;
                }
                break;
            }
            if (GO_FILE_LINE_PATTERN.matcher(current).matches()) {
                fileLines++;
                i++;
                continue;
            }
            if (GO_HEADER_PATTERN.matcher(current).matches()
                    || (i + 1 < lines.size() && GO_FILE_LINE_PATTERN.matcher(lines.get(i + 1)).matches())) {
                i++;
                continue;
            }
            break;
        }
        return fileLines >= 2 ? i : start;
    }

    private static TraceScanResult scanAtTrace(List<String> lines, int firstFrameIndex) {
        int i = firstFrameIndex;
        int frameCount = 0;
        while (i < lines.size()) {
            String current = lines.get(i);
            if (AT_FRAME_PATTERN.matcher(current).matches()) {
                frameCount++;
                i++;
                continue;
            }
            if (AT_CONTINUATION_PATTERN.matcher(current).matches()) {
                i++;
                continue;
            }
            break;
        }
        return new TraceScanResult(i, frameCount);
    }

    private static void registerBlock(List<String> lines, int startInclusive, int endExclusive,
            Map<String, ExtractedStackTrace> sink) {
        List<String> rawBlock = new ArrayList<>();
        List<String> canonicalLines = new ArrayList<>();
        for (int idx = startInclusive; idx < endExclusive; idx++) {
            String line = lines.get(idx);
            if (line == null || line.isBlank()) {
                continue;
            }
            String trimmed = line.trim();
            rawBlock.add(line);
            canonicalLines.add(canonicalizeLine(trimmed));
        }
        if (canonicalLines.isEmpty()) {
            return;
        }
        String rawTrace = String.join("\n", rawBlock);
        String canonical = String.join("\n", canonicalLines);
        String fingerprint = sha256Hex(canonical);
        sink.putIfAbsent(fingerprint, new ExtractedStackTrace(fingerprint, rawTrace));
    }

    private static String stripLogPrefix(String line) {
        if (line == null || line.isEmpty()) {
            return "";
        }
        Matcher matcher = LOG_PREFIX_PATTERN.matcher(line);
        if (matcher.find()) {
            return line.substring(matcher.end());
        }
        return line;
    }

    private static String canonicalizeLine(String line) {
        String normalized = THREAD_NAME_PATTERN.matcher(line).replaceFirst("Exception in thread ");
        normalized = OBJECT_HASH_PATTERN.matcher(normalized).replaceAll("@<hex>");
        normalized = HEX_ADDRESS_PATTERN.matcher(normalized).replaceAll("0x<hex>");
        normalized = WHITESPACE_PATTERN.matcher(normalized).replaceAll(" ").trim();
        return normalized;
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    @RegisterForReflection
    private record TraceScanResult(int endIndex, int frameCount) {
    }

    @RegisterForReflection
    public record ExtractedStackTrace(String fingerprint, String stackTrace) {
    }
}
