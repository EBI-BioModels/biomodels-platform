package net.biomodels.jummp.core

import grails.test.spock.IntegrationSpec

/**
 * Covers JBM-839: MailingService.wrapHtml() renders the real email shell with both funders. Nothing is sent.
 */
class MailingShellSpec extends IntegrationSpec {
    def mailingService

    void "a wrapped email carries the body, the footer note, the funding credit and both logos"() {
        when:
        String html = mailingService.wrapHtml("<p>A body</p>", [footerNote: "A footer note"])
        List<String> logos = html.findAll(/images\/email\/\w+\.png/)

        then:
        html.contains("<p>A body</p>")
        html.contains("A footer note")
        html.contains("BioModels is funded and hosted by the")
        logos == ["images/email/BIOMODELS_logo_white.png", "images/email/EARLHAM_logo_white.png", "images/email/UFL_LSM_logo_white.png"]
        html.contains('src="https://www.biomodels.org/static-assets/images/email/BIOMODELS_logo_white.png"')
        html.contains('src="https://www.biomodels.org/static-assets/images/email/EARLHAM_logo_white.png"')
        html.contains('src="https://www.biomodels.org/static-assets/images/email/UFL_LSM_logo_white.png"')
        !html.contains("#ED6B21")
        !html.contains("#072C55")
        !html.contains("University of Florida Health")
    }
}
