package org.adham.drivdeck;

import org.xml.sax.Attributes;
import org.xml.sax.EntityResolver;
import org.xml.sax.ErrorHandler;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.XMLReader;
import org.xml.sax.helpers.DefaultHandler;

import java.io.BufferedInputStream;
import java.io.InputStream;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

import javax.xml.parsers.SAXParserFactory;

/**
 * Streaming XMLTV reader. Uses SAX so large guides are never loaded into memory as a whole,
 * accepts plain or gzip-compressed feeds, never resolves external entities or DTDs, and can
 * filter down to the channels a provider actually references.
 */
public final class EpgXmltv {
    private static final Pattern TIME = Pattern.compile(
            "^(\\d{4})(\\d{2})(\\d{2})(\\d{2})(\\d{2})(\\d{2})?\\s*(?:(Z)|([+-])(\\d{2}):?(\\d{2}))?$");

    public interface Sink {
        void onChannel(String id, List<String> names);

        void onProgramme(EpgProgramme programme);
    }

    /** Keeps only channels that a playlist references, by identifier or by display name. */
    public static final class Filter {
        private final Set<String> wantedIds = new HashSet<>();
        private final Set<String> wantedNames = new HashSet<>();
        private final Set<String> acceptedIds = new HashSet<>();

        public void addId(String id) {
            String value = id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
            if (!value.isEmpty()) {
                wantedIds.add(value);
            }
        }

        public void addName(String name) {
            String value = EpgMatcher.normalize(name);
            if (!value.isEmpty()) {
                wantedNames.add(value);
            }
        }

        public boolean isEmpty() {
            return wantedIds.isEmpty() && wantedNames.isEmpty();
        }

        public boolean wantsChannel(String id, List<String> displayNames) {
            String lower = id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
            if (lower.isEmpty()) {
                return false;
            }
            if (isEmpty() || wantedIds.contains(lower) || wantedNames.contains(EpgMatcher.normalize(id))) {
                acceptedIds.add(lower);
                return true;
            }
            if (displayNames != null) {
                for (String name : displayNames) {
                    if (wantedNames.contains(EpgMatcher.normalize(name))) {
                        acceptedIds.add(lower);
                        return true;
                    }
                }
            }
            return false;
        }

        public boolean wantsProgramme(String channelId) {
            String lower = channelId == null ? "" : channelId.trim().toLowerCase(Locale.ROOT);
            if (lower.isEmpty()) {
                return false;
            }
            if (isEmpty() || acceptedIds.contains(lower) || wantedIds.contains(lower)) {
                return true;
            }
            return wantedNames.contains(EpgMatcher.normalize(channelId));
        }
    }

    private EpgXmltv() {
    }

    /** Parses an XMLTV stream, delivering accepted channels and programmes to the sink. */
    public static int parse(InputStream input, Sink sink, Filter filter, long pruneBeforeMillis)
            throws Exception {
        BufferedInputStream buffered = input instanceof BufferedInputStream
                ? (BufferedInputStream) input : new BufferedInputStream(input, 64 * 1024);
        InputStream stream = buffered;
        buffered.mark(2);
        int first = buffered.read();
        int second = buffered.read();
        buffered.reset();
        if (first == 0x1f && second == 0x8b) {
            stream = new GZIPInputStream(buffered, 64 * 1024);
        }
        SAXParserFactory factory = SAXParserFactory.newInstance();
        factory.setNamespaceAware(false);
        setFeature(factory, "http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        setFeature(factory, "http://xml.org/sax/features/external-general-entities", false);
        setFeature(factory, "http://xml.org/sax/features/external-parameter-entities", false);
        try {
            factory.setFeature(javax.xml.XMLConstants.FEATURE_SECURE_PROCESSING, true);
        } catch (Exception ignored) {
        }
        XMLReader reader = factory.newSAXParser().getXMLReader();
        Handler handler = new Handler(sink, filter, pruneBeforeMillis);
        reader.setContentHandler(handler);
        reader.setErrorHandler(handler);
        reader.setEntityResolver(handler);
        reader.parse(new InputSource(stream));
        return handler.count;
    }

    private static void setFeature(SAXParserFactory factory, String name, boolean value) {
        try {
            factory.setFeature(name, value);
        } catch (Exception ignored) {
        }
    }

    /** Parses "YYYYMMDDHHmmss +HHMM" into UTC epoch milliseconds; -1 when unreadable. */
    public static long parseXmltvTime(String value) {
        if (value == null) {
            return -1;
        }
        Matcher matcher = TIME.matcher(value.trim());
        if (!matcher.matches()) {
            return -1;
        }
        try {
            int year = Integer.parseInt(matcher.group(1));
            int month = Integer.parseInt(matcher.group(2));
            int day = Integer.parseInt(matcher.group(3));
            int hour = Integer.parseInt(matcher.group(4));
            int minute = Integer.parseInt(matcher.group(5));
            int second = matcher.group(6) == null ? 0 : Integer.parseInt(matcher.group(6));
            int offsetMinutes = 0;
            if (matcher.group(8) != null) {
                int sign = matcher.group(8).equals("-") ? -1 : 1;
                offsetMinutes = sign * (Integer.parseInt(matcher.group(9)) * 60
                        + Integer.parseInt(matcher.group(10)));
            }
            Calendar calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US);
            calendar.clear();
            calendar.setLenient(false);
            calendar.set(year, month - 1, day, hour, minute, second);
            return calendar.getTimeInMillis() - offsetMinutes * 60_000L;
        } catch (RuntimeException ignored) {
            return -1;
        }
    }

    private static final class Handler extends DefaultHandler implements EntityResolver, ErrorHandler {
        private final Sink sink;
        private final Filter filter;
        private final long pruneBefore;
        int count;

        private boolean inChannel;
        private boolean inProgramme;
        private String channelId = "";
        private List<String> channelNames = new ArrayList<>();
        private String programmeChannel = "";
        private long programmeStart = -1;
        private long programmeStop = -1;
        private String programmeTitle = "";
        private String programmeDesc = "";
        private StringBuilder buffer;
        private String capture = "";

        Handler(Sink sink, Filter filter, long pruneBefore) {
            this.sink = sink;
            this.filter = filter;
            this.pruneBefore = pruneBefore;
        }

        @Override
        public void startElement(String uri, String localName, String qName, Attributes attributes) {
            String name = localName != null && !localName.isEmpty() ? localName : qName;
            if (name.indexOf(':') >= 0) {
                name = name.substring(name.indexOf(':') + 1);
            }
            if ("channel".equals(name)) {
                inChannel = true;
                channelId = clean(attributes.getValue("id"));
                channelNames = new ArrayList<>();
                buffer = null;
                capture = "";
            } else if (inChannel && "display-name".equals(name)) {
                buffer = new StringBuilder();
                capture = "display-name";
            } else if ("programme".equals(name)) {
                inProgramme = true;
                programmeChannel = clean(attributes.getValue("channel"));
                programmeStart = parseXmltvTime(attributes.getValue("start"));
                programmeStop = parseXmltvTime(attributes.getValue("stop"));
                programmeTitle = "";
                programmeDesc = "";
                buffer = null;
                capture = "";
            } else if (inProgramme && programmeTitle.isEmpty() && "title".equals(name)) {
                buffer = new StringBuilder();
                capture = "title";
            } else if (inProgramme && programmeDesc.isEmpty() && "desc".equals(name)) {
                buffer = new StringBuilder();
                capture = "desc";
            }
        }

        @Override
        public void characters(char[] ch, int start, int length) {
            if (buffer != null) {
                buffer.append(ch, start, length);
            }
        }

        @Override
        public void endElement(String uri, String localName, String qName) throws SAXException {
            String name = localName != null && !localName.isEmpty() ? localName : qName;
            if (name.indexOf(':') >= 0) {
                name = name.substring(name.indexOf(':') + 1);
            }
            if ("display-name".equals(capture) && "display-name".equals(name)) {
                String value = clean(buffer == null ? null : buffer.toString());
                if (!value.isEmpty() && channelNames.size() < 8) {
                    channelNames.add(value);
                }
                buffer = null;
                capture = "";
            } else if ("title".equals(capture) && "title".equals(name)) {
                programmeTitle = clean(buffer == null ? null : buffer.toString());
                buffer = null;
                capture = "";
            } else if ("desc".equals(capture) && "desc".equals(name)) {
                programmeDesc = clean(buffer == null ? null : buffer.toString());
                buffer = null;
                capture = "";
            } else if ("channel".equals(name) && inChannel) {
                inChannel = false;
                buffer = null;
                capture = "";
                if (Thread.currentThread().isInterrupted()) {
                    throw cancelled();
                }
                if (!channelId.isEmpty() && (filter == null
                        || filter.wantsChannel(channelId, channelNames))) {
                    sink.onChannel(channelId, channelNames);
                }
            } else if ("programme".equals(name) && inProgramme) {
                inProgramme = false;
                buffer = null;
                capture = "";
                if (Thread.currentThread().isInterrupted()) {
                    throw cancelled();
                }
                if (!programmeChannel.isEmpty() && !programmeTitle.isEmpty()
                        && programmeStop > programmeStart && programmeStart > 0
                        && (pruneBefore <= 0 || programmeStop > pruneBefore)
                        && (filter == null || filter.wantsProgramme(programmeChannel))) {
                    sink.onProgramme(new EpgProgramme(programmeChannel, programmeTitle,
                            programmeDesc, programmeStart, programmeStop));
                    count++;
                }
            }
        }

        private static SAXException cancelled() {
            return new SAXException("EPG refresh cancelled");
        }

        @Override
        public InputSource resolveEntity(String publicId, String systemId) {
            return new InputSource(new StringReader(""));
        }

        @Override
        public void warning(SAXParseException exception) {
        }

        @Override
        public void error(SAXParseException exception) {
        }

        @Override
        public void fatalError(SAXParseException exception) throws SAXException {
            throw exception;
        }
    }

    private static String clean(String value) {
        if (value == null) {
            return "";
        }
        return value.replace('\u00a0', ' ').trim();
    }
}
