package net.biomodels.jummp.core

import grails.test.mixin.TestMixin
import grails.test.mixin.web.GroovyPageUnitTestMixin
import spock.lang.Specification
import spock.lang.Unroll

/**
 * Covers JBM-839: the shell shared by the transactional emails credits the Earlham Institute and the University of
 * Florida, in that order, with neutral colours.
 */
@TestMixin(GroovyPageUnitTestMixin)
class EmailShellSpec extends Specification {

    private String renderShell(Map model = [:]) {
        render(template: "/templates/email/shell", model: [
                bodyContent    : "<p>Hello there</p>",
                rootUrl        : "https://example.org",
                staticAssetsUrl: "https://assets.example.org/files",
                footerNote     : null] + model).toString()
    }

    void "the funders' logos are shown in order, with alternative text, from the static assets server"() {
        when:
        String html = renderShell()
        List<String> images = html.findAll(/(?s)<img\s[^>]*>/).drop(1)

        then:
        images.size() == 2
        images[0].contains('src="https://assets.example.org/files/images/email/EARLHAM_logo_white.png"')
        images[0].contains('alt="Earlham Institute"')
        images[1].contains('src="https://assets.example.org/files/images/email/UFL_LSM_logo_white.png"')
        images[1].contains('alt="University of Florida Laboratory for Systems Medicine"')
        images[0].contains('width="170" height="68"')
        images[1].contains('width="200" height="80"')
    }

    void "the BioModels logo is on the right of the header, linked to the site"() {
        when:
        String html = renderShell()
        String image = html.findAll(/(?s)<img\s[^>]*>/)[0]

        then:
        image.contains('src="https://assets.example.org/files/images/email/BIOMODELS_logo_white.png"')
        image.contains('alt="BioModels"')
        image.contains('width="56" height="56"')
        html.indexOf('BioModels</td>') < html.indexOf('BIOMODELS_logo_white.png')
        html.indexOf('BIOMODELS_logo_white.png') < html.indexOf('padding:32px;font-size:15px')
        html =~ /(?s)<td align="right"[^>]*><a href="https:\/\/example\.org"[^>]*><img src="[^"]*BIOMODELS_logo_white/
    }

    void "a logo keeps its proportions when the screen is narrower than it"() {
        expect:
        renderShell().findAll(/(?s)<img\s[^>]*>/).every { it.contains("max-width:100%;height:auto;") }
    }

    @Unroll
    void "the funding credit is written out as text, footer note given: #footerNote"() {
        when:
        String text = renderShell(footerNote: footerNote).replaceAll(/<[^>]+>/, "").replaceAll(/\s+/, " ")

        then:
        text.contains("BioModels is funded and hosted by the Earlham Institute, Norwich, UK, and the Laboratory " +
                "for Systems Medicine, Division of Pulmonary, Critical Care &amp; Sleep Medicine, Department of " +
                "Medicine, University of Florida, Gainesville, USA.")
        text.contains(expectedNote)

        where:
        footerNote            | expectedNote
        null                  | "replies are not monitored"
        "<b>A custom note</b>" | "A custom note"
    }

    void "the body is inserted as HTML"() {
        expect:
        renderShell().contains("<p>Hello there</p>")
    }

    void "the header and accent bar use the neutral colours and the logos follow the credit"() {
        when:
        String html = renderShell()

        then:
        html.contains('background-color:#374151;height:5px;')
        html.contains('background-color:#ffffff;padding:24px 32px 20px;border-bottom:1px solid #E5E7EB;')
        html.contains('letter-spacing:0.5px;vertical-align:middle;">BioModels</td>')
        html.indexOf('EARLHAM_logo_white') > html.indexOf('BioModels is funded and hosted by the')
    }

    void "no University of Florida colours, copyright line or single-institution sub-heading remain"() {
        when:
        String html = renderShell()

        then:
        ["#ED6B21", "#072C55", "#D3DEEB", "#007c82", "©", "&copy;", "University of Florida Health", "&bull;"].every {
            !html.toLowerCase().contains(it.toLowerCase())
        }
    }
}
