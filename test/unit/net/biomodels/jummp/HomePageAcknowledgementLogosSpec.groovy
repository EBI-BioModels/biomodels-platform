package net.biomodels.jummp

import grails.test.mixin.TestMixin
import grails.test.mixin.web.GroovyPageUnitTestMixin
import spock.lang.Specification
import spock.lang.Unroll

/** Renders the funder logos of the home page card, which has no controller behind it, and of the Acknowledgements page. */
@TestMixin(GroovyPageUnitTestMixin)
class HomePageAcknowledgementLogosSpec extends Specification {
    static final List<String> LOGOS = ["EARLHAM_logo.png", "UFL_LSM_logo.png"]
    static final List<String> PAST_FUNDER_LOGOS =
        ["EMBL_logo_lo_res_0.jpg", "bbsrc_logo.png", "IMI_logo-small.png", "FP7_logo-small.png"]

    String savedUrl

    def setup() {
        // no controller has run yet
        savedUrl = CommonController.bmStaticAssetsURL
        CommonController.bmStaticAssetsURL = null
    }

    def cleanup() {
        CommonController.bmStaticAssetsURL = savedUrl
    }

    @Unroll
    void "the logos come from #expected when the server is #serverURL"() {
        given:
        grailsApplication.config.grails.serverURL = serverURL
        // always set it: the developer's own properties file may already hold a value
        grailsApplication.config.jummp.web.staticAssets.server = configured ?: ""

        when:
        String html = render(template: "/templates/biomodels/homePage/hp-row-3")

        then:
        LOGOS.every { html.contains("src=\"$expected/images/$it\"") }
        !PAST_FUNDER_LOGOS.any { html.contains(it) }
        !html.contains("Previously")
        !html.contains("wwwdev.ebi.ac.uk")

        where:
        serverURL                         | configured                            | expected
        "https://www.biomodels.org"       | null                                  | "https://www.biomodels.org/static-assets"
        "http://localhost:8080/biomodels" | null                                  | "https://www.biomodels.org/static-assets"
        "https://test.biomodels.net"      | null                                  | "https://test.biomodels.net/static-assets"
        new ConfigObject()                | null                                  | "https://www.biomodels.org/static-assets"
        "http://localhost:8080/biomodels" | "https://assets.example.org/assets/"  | "https://assets.example.org/assets"
    }

    void "the Acknowledgements page takes the host logos from the configured server and shows them first"() {
        given:
        String page = new File("jummp-plugins/jummp-plugin-web-application/grails-app/views/jummp/acknowledgements.gsp")
            .getText("UTF-8")

        when:
        String html = applyTemplate(page, [bmStaticAssetsURL: "https://assets.example.org/assets",
                                           titleCode: "jummp.acknowledgements.biomodels.title"])
        int earlham = html.indexOf('src="https://assets.example.org/assets/images/EARLHAM_logo.png"')
        int florida = html.indexOf('src="https://assets.example.org/assets/images/UFL_LSM_logo.png"')

        int pastFunders = html.indexOf('alt="EMBL logo"')
        int sbml = html.indexOf('src="https://assets.example.org/assets/icons/SBML.png"')

        then:
        earlham >= 0
        florida > earlham
        pastFunders > florida
        sbml > pastFunders
        !html.contains("BioModels developers</h3>")
        !html.contains("EMBL-EBI logo")
    }
}
