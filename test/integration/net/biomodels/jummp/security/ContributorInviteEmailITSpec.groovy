package net.biomodels.jummp.security

import grails.test.spock.IntegrationSpec
import net.biomodels.jummp.core.JummpIntegrationTest
import net.biomodels.jummp.model.Model
import net.biomodels.jummp.model.ModelFormat
import net.biomodels.jummp.model.Revision
import net.biomodels.jummp.plugins.security.ContributorController
import net.biomodels.jummp.plugins.security.User

/**
 * Covers JBM-839: the invitation to contribute has neutral Accept and Decline buttons. The mailing service of the
 * controller only records the message, so nothing is sent.
 */
class ContributorInviteEmailITSpec extends IntegrationSpec {
    def mailingService

    void setup() {
        new JummpIntegrationTest().createUserAndRoles()
    }

    void "the invitation email has neutral Accept and Decline buttons"() {
        given: "a model revision to invite someone to"
        Model model = new Model(vcsIdentifier: "test-invite/", submissionId: "INVITETEST1")
        Revision revision = new Revision(model: model, vcsId: "abc123", revisionNumber: 1,
            owner: User.findByUsername("testuser"), minorRevision: false, name: "", description: "", comment: "",
            uploadDate: new Date(), format: ModelFormat.findByIdentifierAndFormatVersion("UNKNOWN", "*"))
        model.addToRevisions(revision)
        model.save(flush: true, failOnError: true)

        and: "a controller that renders the real shell and records what it would send"
        List<Map> sent = []
        ContributorController controller = new ContributorController()
        controller.modelService = [getModel: { String id -> model }]
        controller.contributorService = [findOrCreateInvite: { Object[] args -> [:] }]
        controller.mailingService = [
            wrapHtml: { String body, Map opts -> mailingService.wrapHtml(body, opts) },
            send    : { Map message -> sent << message }
        ]
        controller.params.putAll(modelId: "INVITETEST1", revisionNumber: "1", inviterName: "Ada",
            inviterUsername: "testuser", inviterEmail: "ada@example.com", inviteeEmail: "grace@example.com",
            role: "Curator")

        when:
        controller.invite()
        String html = sent.first().html

        then:
        sent.size() == 1
        (html =~ /<a href="[^"]+op=accept[^"]*" style="[^"]*background-color:#374151;color:#ffffff;[^"]*">Accept<\/a>/).find()
        (html =~ /<a href="[^"]+op=reject[^"]*" style="[^"]*background-color:#ffffff;color:#1F2937;border:1px solid #6B7280;[^"]*">Decline<\/a>/).find()
        !html.contains("#007c82")
        !html.contains("#cccccc")
    }
}
