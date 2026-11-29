package net.biomodels.jummp.utils

import groovy.xml.XmlUtil

import java.util.regex.Matcher
import java.util.regex.Pattern

/**
 * Keeps notification bodies, which are HTML, safe to show on the notification page and to send by email.
 *
 * Values are escaped before they are put into a body. Bodies stored before that was done (JBM-841) still hold
 * what users typed, so the notification page also cleans every body it shows.
 */
class NotificationHtml {
    /** The elements, besides links, that the notification messages in messages.properties use. */
    private static final Set<String> FORMATTING = ["b", "br", "em", "hr", "i", "li", "ol", "p", "strong", "ul"].toSet()
    /**
     * A start or end tag whose attributes, if any, are double-quoted. The quantifiers are possessive so that a long
     * or malformed body cannot make the match backtrack.
     */
    private static final Pattern TAG = Pattern.compile(
            '<(/?+)([a-zA-Z][a-zA-Z0-9]*+)((?:\\s++[a-zA-Z-]++\\s*+=\\s*+"[^"<>]*+")*+)\\s*+/?+>')
    private static final Pattern HREF = Pattern.compile('(?i)(?:^|\\s)href\\s*+=\\s*+"([^"<>]*+)"')
    private static final Pattern SAFE_URL = Pattern.compile('(?i)^(?:https?://|mailto:).*')
    /** An ampersand that does not already start a character reference. */
    private static final Pattern BARE_AMPERSAND = Pattern.compile(
            '&(?!(?:[a-zA-Z][a-zA-Z0-9]{1,31}|#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6});)')

    /**
     * @param value any value, usually text supplied by a user
     * @return the value as text that HTML shows literally, in element content and in quoted attributes
     */
    static String escape(final Object value) {
        value == null ? null : XmlUtil.escapeXml(value.toString())
    }

    /**
     * Rebuilds a body so that the only markup in it is plain formatting and links to http, https or mailto
     * addresses. Anything else is shown as text, and all other attributes, such as styles and event handlers, are
     * dropped.
     *
     * @param body a notification body
     * @return the body, safe to insert into a page
     */
    static String sanitise(final String body) {
        if (!body) {
            return ""
        }
        StringBuilder safe = new StringBuilder(body.length())
        Matcher tags = TAG.matcher(body)
        int end = 0
        while (tags.find()) {
            safe.append(asText(body.substring(end, tags.start())))
            boolean closing = tags.group(1) == "/"
            String name = tags.group(2).toLowerCase(Locale.ENGLISH)
            if (name == "a") {
                safe.append(closing ? "</a>" : link(tags.group(3)))
            } else if (name in FORMATTING) {
                safe.append(closing ? "</" : "<").append(name).append(">")
            } else {
                safe.append(asText(tags.group()))
            }
            end = tags.end()
        }
        safe.append(asText(body.substring(end))).toString()
    }

    private static String link(final String attributes) {
        Matcher href = HREF.matcher(attributes ?: "")
        String url = href.find() ? href.group(1).trim() : ""
        SAFE_URL.matcher(url).matches() ?
                '<a href="' + asText(url) + '" target="_blank" rel="noopener noreferrer">' : "<a>"
    }

    /** Escapes markup while leaving existing character references, such as &amp;lt; or &amp;emsp;, as they are. */
    private static String asText(final String text) {
        BARE_AMPERSAND.matcher(text).replaceAll('&amp;')
                .replace("<", "&lt;").replace(">", "&gt;").replace('"', "&quot;").replace("'", "&#39;")
    }
}
