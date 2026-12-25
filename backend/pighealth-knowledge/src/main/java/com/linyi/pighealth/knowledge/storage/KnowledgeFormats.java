package com.linyi.pighealth.knowledge.storage;

import static com.linyi.pighealth.system.exception.ApiError.*;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.linyi.pighealth.system.exception.ApiError;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import javax.xml.stream.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import java.util.regex.Pattern;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.utils.SeekableInMemoryByteChannel;

/** Shared upload/preview contract; archived formats are accepted only as passive content. */
public final class KnowledgeFormats {
    public static final int MAX_BYTES = 8 * 1024 * 1024;
    private static final long MAX_ARCHIVE_BYTES = 64L * 1024 * 1024;
    private static final int MAX_ENTRY_BYTES = 16 * 1024 * 1024;
    private static final int MAX_ENTRIES = 1024;

    public record Format(String extension, String label, String contentType, String previewMode) {}
    public record Manifest(int maxBytes, List<Format> formats) {}
    private static final Manifest MANIFEST = new Manifest(MAX_BYTES, List.of(
        new Format("pdf", "PDF", "application/pdf", "pdf"),
        new Format("md", "Markdown", "text/plain", "markdown"),
        new Format("txt", "TXT", "text/plain", "text"),
        new Format("docx", "Word", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "docx"),
        new Format("xlsx", "Excel", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "xlsx"),
        new Format("pptx", "PowerPoint", "application/vnd.openxmlformats-officedocument.presentationml.presentation", "pptx"),
        new Format("csv", "CSV", "text/csv", "csv"),
        new Format("tsv", "TSV", "text/tab-separated-values", "csv"),
        new Format("html", "HTML", "text/html", "text"),
        new Format("htm", "HTM", "text/html", "text"),
        new Format("json", "JSON", "application/json", "text"),
        new Format("xml", "XML", "application/xml", "text"),
        new Format("yaml", "YAML", "application/yaml", "text"),
        new Format("log", "LOG", "text/plain", "text"),
        new Format("odt", "OpenDocument", "application/vnd.oasis.opendocument.text", "odt"),
        new Format("epub", "EPUB", "application/epub+zip", "epub"),
        new Format("rtf", "RTF", "application/rtf", "rtf")
    ));
    private record ArchiveMember(String name, String digest) {}
    private static final Set<String> ARCHIVES = Set.of("docx", "xlsx", "pptx", "odt", "epub");
    private static final ObjectMapper JSON = new ObjectMapper(JsonFactory.builder()
        .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(100).maxStringLength(MAX_BYTES).build())
        .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build())
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final Pattern HTML_ROOT = Pattern.compile("(?is)^(?:\\s|\\ufeff)*(?:<!doctype\\s+html\\s*>\\s*)?(?:<!--.*?-->\\s*)*<(?:html|head|body|article|section|div|p|h[1-6]|table|ul|ol|main|header|footer|span|pre|blockquote)(?:\\s|>|/)");
    private KnowledgeFormats() {}
    public static Manifest manifest() { return MANIFEST; }
    public static Format format(String extension) {
        return MANIFEST.formats().stream().filter(f -> f.extension().equals(extension)).findFirst()
            .orElseThrow(() -> new ApiError(415, "INVALID_DOCUMENT"));
    }

    private static void valid(boolean condition) { require(condition, 415, "INVALID_DOCUMENT"); }
    private static void limit(boolean condition) { require(condition, 415, "ARCHIVE_LIMIT"); }

    public static String check(String filename, byte[] bytes) {
        require(bytes.length > 0 && bytes.length <= MAX_BYTES, 422, "DOCUMENT_SIZE");
        String name = field(filename, 255).toLowerCase(Locale.ROOT);
        require(!name.contains("/") && !name.contains("\\") && !name.contains(":")
            && name.chars().noneMatch(c -> c < 32 || c == 127), 422, "INVALID_FILENAME");
        int dot = name.lastIndexOf('.');
        valid(dot > 0 && dot < name.length() - 1);
        String ext = format(name.substring(dot + 1)).extension();
        try {
            if ("pdf".equals(ext)) valid(starts(bytes, "%PDF-"));
            else if (ARCHIVES.contains(ext)) validateArchive(ext, bytes);
            else validateText(ext, bytes);
        } catch (ApiError e) { throw e; }
        catch (IOException | XMLStreamException | RuntimeException e) {
            throw new ApiError(415, "INVALID_DOCUMENT");
        }
        return ext;
    }

    private static boolean starts(byte[] data, String prefix) {
        return Arrays.equals(Arrays.copyOf(data, Math.min(data.length, prefix.length())), prefix.getBytes(StandardCharsets.US_ASCII));
    }

    private static void validateText(String ext, byte[] bytes) throws IOException, XMLStreamException {
        String text = new String(bytes, StandardCharsets.UTF_8);
        valid(Arrays.equals(bytes, text.getBytes(StandardCharsets.UTF_8))
            && !text.replace("\ufeff", "").isBlank()
            && text.codePoints().noneMatch(c -> (c < 32 && c != '\t' && c != '\n' && c != '\r') || c == 127));
        String plain = text.startsWith("\ufeff") ? text.substring(1) : text;
        switch (ext) {
            case "json" -> valid(JSON.readTree(plain) != null);
            case "xml" -> parseXml(bytes, false, false);
            case "yaml" -> {
                LoaderOptions opts = new LoaderOptions();
                opts.setAllowDuplicateKeys(false);
                opts.setAllowRecursiveKeys(false);
                opts.setMaxAliasesForCollections(20);
                opts.setNestingDepthLimit(60);
                opts.setCodePointLimit(MAX_BYTES);
                valid(new Yaml(new SafeConstructor(opts)).load(plain) != null);
            }
            case "html", "htm" -> {
                valid(HTML_ROOT.matcher(plain).find());
                String folded = plain.toLowerCase(Locale.ROOT);
                valid(!folded.contains("<!entity") && !folded.matches("(?s).*<!doctype[^>]*(?:system|public)\\s+.*"));
            }
            case "csv", "tsv" -> delimited(plain, "csv".equals(ext) ? ',' : '\t');
            case "rtf" -> {
                String folded = plain.toLowerCase(Locale.ROOT);
                valid(folded.startsWith("{\\rtf1") && plain.stripTrailing().endsWith("}")
                  && !Pattern.compile("\\\\(?:object|objdata|filetbl|field|datastore|bin)(?![a-z])").matcher(folded).find());
            }
            default -> {}
        }
    }

    /** Bounded RFC-style quoted fields, no evaluation or coercion of spreadsheet formula text. */
    private static void delimited(String text, char delimiter) {
        boolean quoted = false, fieldStart = true, endedQuote = false;
        for (int i=0; i<text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i+1 < text.length() && text.charAt(i+1) == '"') i++;
                    else { quoted = false; endedQuote = true; }
                }
            } else if (c == delimiter || c == '\r' || c == '\n') {
                fieldStart = true; endedQuote = false;
            } else if (c == '"') {
                valid(fieldStart && !endedQuote); quoted = true; fieldStart = false;
            } else {
                valid(!endedQuote); fieldStart = false;
            }
        }
        valid(!quoted);
    }

    /** Reject DTD, external entities and external relationships; never resolve any external resource. */
    private static void parseXml(byte[] data, boolean relationshipFile, boolean packaged) throws XMLStreamException {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setXMLResolver((publicId, systemId, baseUri, namespace) -> { throw new XMLStreamException("External XML resource"); });
        XMLStreamReader reader = factory.createXMLStreamReader(new ByteArrayInputStream(data));
        try {
            int depth = 0;
            while (reader.hasNext()) {
                int event = reader.next();
                valid(event != XMLStreamConstants.DTD && event != XMLStreamConstants.ENTITY_REFERENCE);
                if (event == XMLStreamConstants.START_ELEMENT) {
                    valid(++depth <= 100 && reader.getAttributeCount() <= 256);
                    String localName = reader.getLocalName().toLowerCase(Locale.ROOT);
                    valid(!packaged || !Set.of("script", "iframe", "object", "embed", "applet").contains(localName));
                    for (int a=0; a<reader.getAttributeCount(); a++) {
                        String attribute = reader.getAttributeLocalName(a).toLowerCase(Locale.ROOT);
                        if (packaged && (attribute.equals("src") || (attribute.equals("href") && !localName.equals("a")))) {
                            String value = reader.getAttributeValue(a);
                            valid(!value.matches("(?is)^(?:[a-z][a-z0-9+.-]*:|//).*"));
                        }
                    }
                    if (relationshipFile) {
                        String mode = reader.getAttributeValue(null,"TargetMode");
                        valid(!"external".equalsIgnoreCase(mode));
                        String target = reader.getAttributeValue(null,"Target");
                        valid(target == null || !target.matches("(?is)^(?:[a-z][a-z0-9+.-]*:|//).*"));
                    }
                } else if (event == XMLStreamConstants.END_ELEMENT) depth--;
            }
        } finally { reader.close(); }
    }

    private static void validateArchive(String ext, byte[] bytes) throws IOException, XMLStreamException {
        valid(starts(bytes, "PK\u0003\u0004"));
        checkEndOfCentralDirectory(bytes);
        // Inspect the central directory *and* sequential local records. This avoids accepting
        // an archive whose parser-facing local header and central-listing disagree.
        try (var metadata = org.apache.commons.compress.archivers.zip.ZipFile.builder().setSeekableByteChannel(new SeekableInMemoryByteChannel(bytes)).get()) {
            var iterator = metadata.getEntries(); int count = 0;
            while (iterator.hasMoreElements()) {
                ZipArchiveEntry entry = iterator.nextElement();
                limit(++count <= MAX_ENTRIES);
                valid(!entry.isUnixSymlink() && !entry.getGeneralPurposeBit().usesEncryption());
            }
        }
        Path tmp = Files.createTempFile("knowledge-format-", ".zip");
        try {
            Files.write(tmp, bytes);
            Map<String, ArchiveMember> central = new HashMap<>();
            Map<String, byte[]> special = new HashMap<>();
            long expanded = 0;
            try (ZipFile zip = new ZipFile(tmp.toFile(), StandardCharsets.UTF_8)) {
                var entries = zip.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry e = entries.nextElement();
                    String n = e.getName();
                    safeName(n);
                    limit(central.size() < MAX_ENTRIES);
                    valid(!central.containsKey(n.toLowerCase(Locale.ROOT)));
                    long size = e.getSize(), packed = e.getCompressedSize();
                    limit(size >= 0 && size <= MAX_ENTRY_BYTES && packed >= 0
                        && size <= Math.max(16384L, packed*250L));
                    expanded += size;
                    limit(expanded <= MAX_ARCHIVE_BYTES);
                    byte[] content;
                    try (var in = zip.getInputStream(e)) { content = in.readNBytes(MAX_ENTRY_BYTES+1); }
                    valid(content.length == size);
                    CRC32 crc = new CRC32(); crc.update(content);
                    valid(e.getCrc() == crc.getValue());
                    central.put(n.toLowerCase(Locale.ROOT), new ArchiveMember(n, KnowledgeStorage.digest(content)));
                    String folded = n.toLowerCase(Locale.ROOT);
                    if (folded.endsWith(".xml") || folded.endsWith(".rels") || folded.endsWith(".xhtml")
                        || folded.endsWith(".opf") || folded.endsWith(".ncx"))
                        parseXml(content, folded.endsWith(".rels"), true);
                    if (ext.equals("epub") && folded.endsWith(".html")) validateText("html", content);
                    if (Set.of("[content_types].xml", "mimetype", "meta-inf/container.xml", "meta-inf/manifest.xml").contains(folded))
                        special.put(folded, content);
                }
            }
            Set<String> local = new HashSet<>();
            long localExpanded = 0;
            try (var in = new ZipInputStream(new ByteArrayInputStream(bytes), StandardCharsets.UTF_8)) {
                ZipEntry e;
                while ((e = in.getNextEntry()) != null) {
                    safeName(e.getName());
                    String n = e.getName().toLowerCase(Locale.ROOT);
                    valid(central.containsKey(n) && central.get(n).name().equals(e.getName()) && local.add(n));
                    byte[] content = in.readNBytes(MAX_ENTRY_BYTES+1);
                    limit(content.length <= MAX_ENTRY_BYTES);
                    localExpanded += content.length; limit(localExpanded <= MAX_ARCHIVE_BYTES);
                    valid(central.get(n).digest().equals(KnowledgeStorage.digest(content)));
                    in.closeEntry();
                }
            }
            valid(local.equals(central.keySet()));
            switch (ext) {
                case "docx" -> office(central, special, "word/document.xml",
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml");
                case "xlsx" -> office(central, special, "xl/workbook.xml",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml");
                case "pptx" -> office(central, special, "ppt/presentation.xml",
                    "application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml");
                case "odt" -> {
                    valid(mime(special).equals("application/vnd.oasis.opendocument.text")
                        && central.containsKey("content.xml") && central.containsKey("meta-inf/manifest.xml"));
                }
                case "epub" -> {
                    valid(mime(special).equals("application/epub+zip") && central.containsKey("meta-inf/container.xml")
                        && central.keySet().stream().anyMatch(n -> n.endsWith(".opf"))
                        && central.keySet().stream().anyMatch(n -> n.endsWith(".xhtml") || n.endsWith(".html")));
                }
                default -> throw new ApiError(415, "INVALID_DOCUMENT");
            }
        } finally { Files.deleteIfExists(tmp); }
    }

    // Inspect the classic EOCD before any ZIP library builds its entry index. Our
    // byte/entry limits do not need ZIP64, split volumes or trailing polyglot data.
    private static void checkEndOfCentralDirectory(byte[] bytes) {
        int pos = -1;
        for (int i = bytes.length - 22; i >= Math.max(0, bytes.length - 65557); i--) {
            if (bytes[i] == 0x50 && bytes[i + 1] == 0x4b && bytes[i + 2] == 5 && bytes[i + 3] == 6
                    && i + 22 + uint16(bytes, i + 20) == bytes.length) {
                pos = i; break;
            }
        }
        valid(pos >= 0 && uint16(bytes, pos + 4) == 0 && uint16(bytes, pos + 6) == 0);
        int count = uint16(bytes, pos + 10);
        valid(count > 0 && count == uint16(bytes, pos + 8));
        limit(count <= MAX_ENTRIES);
        long centralSize = uint32(bytes, pos + 12), centralStart = uint32(bytes, pos + 16);
        valid(centralSize > 0 && centralStart >= 4 && centralStart + centralSize == pos);
    }

    private static int uint16(byte[] bytes, int index) {
        return (bytes[index] & 255) | ((bytes[index + 1] & 255) << 8);
    }

    private static long uint32(byte[] bytes, int index) {
        return (long) uint16(bytes, index) | ((long) uint16(bytes, index + 2) << 16);
    }

    private static void safeName(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        valid(!name.isBlank() && name.length() <= 512 && !name.startsWith("/") && !name.contains("\\")
            && !name.contains(":") && name.codePoints().noneMatch(c -> c < 32 || c == 127)
            && Arrays.stream(name.split("/")).noneMatch(part -> part.equals(".") || part.equals(".."))
            && !lower.matches(".*\\.(?:exe|dll|js|vbs|cmd|bat|ps1|jar|zip|7z|rar|tar|gz|docm|xlsm|pptm|docx|xlsx|pptx|odt|epub|swf)$")
            && (!lower.endsWith(".bin") || lower.matches("(?:word|xl|ppt)/printersettings/printersettings[0-9]+\\.bin"))
            && !lower.contains("vbaproject") && !lower.contains("/embeddings/") && !lower.contains("/activex/"));
    }

    private static String mime(Map<String, byte[]> special) {
        return new String(special.getOrDefault("mimetype", new byte[0]), StandardCharsets.US_ASCII);
    }

    private static void office(Map<String, ArchiveMember> central, Map<String, byte[]> special, String main, String type) {
        String contentTypes = new String(special.getOrDefault("[content_types].xml", new byte[0]), StandardCharsets.UTF_8);
        valid(central.containsKey(main) && central.containsKey("_rels/.rels") && contentTypes.contains(type)
            && !contentTypes.toLowerCase(Locale.ROOT).contains("macroenabled"));
    }
}







