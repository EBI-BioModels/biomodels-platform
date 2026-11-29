package net.biomodels.jummp.utils

import spock.lang.Specification
import spock.lang.Timeout
import spock.lang.Unroll

/**
 * JBM-841: what users type is escaped before it enters a notification, and stored notifications are cleaned before
 * they are shown.
 */
class NotificationHtmlSpec extends Specification {

    @Unroll
    void "'#value' is escaped as '#expected'"() {
        expect:
        NotificationHtml.escape(value) == expected

        where:
        value                 | expected
        "<b>bold</b>"         | "&lt;b&gt;bold&lt;/b&gt;"
        'say "hi" & \'bye\''  | "say &quot;hi&quot; &amp; &apos;bye&apos;"
        "Nguyễn"              | "Nguyễn"
        42                    | "42"
        null                  | null
    }

    @Unroll
    void "#attack leaves no markup but plain formatting and safe links"() {
        when:
        String cleaned = NotificationHtml.sanitise("<p>before ${attack} after</p>")
        List<String> markup = cleaned.findAll(/<[^>]*>?/)

        then:
        cleaned.contains("before")
        cleaned.contains("after")
        markup.every {
            it ==~ /<\/?(a|b|br|em|hr|i|li|ol|p|strong|ul)>/ ||
                    it ==~ /<a href="(https?:\/\/|mailto:)[^"<>]*" target="_blank" rel="noopener noreferrer">/
        }

        where:
        attack << [
            '<script>alert(1)</script>',
            '<img src=x onerror=alert(1)>',
            '<svg/onload=alert(1)>',
            '<iframe src="https://example.org"></iframe>',
            '<a href="javascript:alert(1)">x</a>',
            '<a href="JaVaScRiPt:alert(1)">x</a>',
            '<a href="data:text/html;base64,PHNjcmlwdD4=">x</a>',
            '<p onclick="alert(1)" style="position:fixed">x</p>',
            '<a href="https://example.org" onmouseover="alert(1)">x</a>',
            '<style>body{display:none}</style>',
            '<form action="https://example.org"><input name="password"></form>',
            "<img src='x' onerror='alert(1)'>",
            '<img src=x onerror="alert(1)"',
            '<a href="https://example.org" <img src=x onerror=alert(1)>>x</a>',
            '<a data-href="javascript:alert(1)">x</a>',
            '<a href="&#106;avascript:alert(1)">x</a>',
            '<a href=javascript:alert(1)>x</a>',
            '<p/onclick=alert(1)>x</p>',
            '<!--<img src=x onerror=alert(1)>-->',
            '<scr<b>ipt>alert(1)</script>'
        ]
    }

    void "the formatting and links of the notification messages are kept"() {
        given:
        String body = '<p>Dear Ada,</p><p><strong><a href="https://www.biomodels.org/M1" target="_blank">M1</a>' +
                '</strong> <em>updated</em><br><hr></p><ol><li>one</li></ol><ul><li>two</li></ul>' +
                '<a href="mailto:contact@biomodels.org">contact</a>'

        when:
        String cleaned = NotificationHtml.sanitise(body)

        then:
        ["<p>Dear Ada,</p>", "<strong>", 'href="https://www.biomodels.org/M1"', 'target="_blank"', "<em>updated</em>",
         "<br>", "<hr>", "<ol><li>one</li></ol>", "<ul><li>two</li></ul>",
         'href="mailto:contact@biomodels.org"', 'rel="noopener noreferrer"'].every { cleaned.contains(it) }
    }

    void "bold and italic text and the end of a link are kept"() {
        expect:
        NotificationHtml.sanitise('<a href="https://example.org"><b>one</b> <i>two</i></a>') ==
                '<a href="https://example.org" target="_blank" rel="noopener noreferrer"><b>one</b> <i>two</i></a>'
    }

    void "escaped text stays text after cleaning"() {
        expect:
        NotificationHtml.sanitise("<p>&lt;script&gt;</p>") == "<p>&lt;script&gt;</p>"
    }

    @Timeout(10)
    void "a very long and a malformed body are cleaned quickly"() {
        expect:
        NotificationHtml.sanitise('<a' + ' x="y"' * 100000 + '>')
        NotificationHtml.sanitise('<a ' * 100000)
    }

    @Unroll
    void "an empty body (#body) is cleaned to an empty string"() {
        expect:
        NotificationHtml.sanitise(body) == ""

        where:
        body << [null, ""]
    }
}
