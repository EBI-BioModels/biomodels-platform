package net.biomodels.jummp.core

import grails.test.spock.IntegrationSpec
import net.biomodels.jummp.core.model.ModelFormatTransportCommand as MFTC
import net.biomodels.jummp.core.model.ModelTransportCommand as MTC
import net.biomodels.jummp.core.model.PublicationLinkProviderTransportCommand as PLPTC
import net.biomodels.jummp.core.model.PublicationTransportCommand as PTC
import net.biomodels.jummp.core.model.RevisionTransportCommand as RTC
import net.biomodels.jummp.model.Model
import net.biomodels.jummp.model.ModelFormat
import net.biomodels.jummp.model.Revision
import net.biomodels.jummp.plugins.security.User
import net.biomodels.jummp.webapp.JummpController
import net.biomodels.jummp.webapp.Notification
import net.biomodels.jummp.webapp.NotificationType as NT
import net.biomodels.jummp.webapp.NotificationUser as NU
import org.springframework.security.core.context.SecurityContextHolder
import spock.lang.Timeout

/**
 * JBM-841: values supplied by users, such as an anonymous visitor's feedback, must be shown as text on the
 * notification page and in notification emails, never interpreted as HTML. The mailing service only records the
 * messages, so nothing is sent.
 */
class NotificationEscapingSpec extends IntegrationSpec {
    private static final String ATTACK = '<img src=x onerror="alert(1)">'

    def notificationService
    def groovyPageRenderer
    def sessionFactory

    private def originalMailingService
    private final List<Map> sent = []

    void setup() {
        // another spec may leave its login behind, and these tests expect none
        SecurityContextHolder.clearContext()
        new JummpIntegrationTest().createUserAndRoles()
        sessionFactory.currentSession.flush()
        originalMailingService = notificationService.mailingService
        notificationService.mailingService = [
            wrapHtml: { Object[] args -> args[0] },
            send    : { Map message -> sent << message }
        ]
    }

    void cleanup() {
        notificationService.mailingService = originalMailingService
    }

    void "markup in feedback is stored and emailed as text"() {
        when:
        notificationService.feedback2Admin([star: 1, email: "visitor@example.com", comment: ATTACK,
                user: User.findByUsername("testuser")])
        Notification stored = Notification.findByNotificationType(NT.FEEDBACK_ARRIVED)

        then:
        stored.body.contains("&lt;img")
        !stored.body.contains("<img")
        !sent.isEmpty()
        sent.every { !it.html.contains("<img") && it.html.contains("&lt;img") }
    }

    void "a long comment full of characters that grow when escaped is still delivered"() {
        when:
        notificationService.feedback2Admin([star: 2, email: "visitor@example.com", comment: "<'\"&>" * 200,
                user: User.findByUsername("testuser")])
        Notification stored = Notification.findByNotificationType(NT.FEEDBACK_ARRIVED)

        then:
        stored != null
        stored.body.length() <= 1024
        stored.body.contains("visitor@example.com")
        stored.body.endsWith("\u2026")
        !stored.body.contains("<")
        !sent.isEmpty()
    }

    void "a value cannot bring in the placeholder for the recipient's name"() {
        when:
        notificationService.feedback2Admin([star: 3, email: "visitor@example.com", comment: "USER_REALNAME",
                user: User.findByUsername("testuser")])

        then:
        !sent.isEmpty()
        sent.every { it.html.contains("USER&#95;REALNAME") }
    }

    void "feedback sent through the controller is escaped once"() {
        given: "the comment as the input filter hands it to the controller"
        JummpController controller = new JummpController()
        Map message
        controller.metaClass.sendMessage = { String destination, Map body -> message = body }
        controller.params.putAll(star: "4", email: "visitor@example.com", comment: "it&#39;s &lt;b&gt;great&lt;/b&gt;")

        when:
        controller.feedback()

        then:
        message.comment == "it's <b>great</b>"
    }

    void "the submission emails show the model name, publication and submitter as text"() {
        given:
        User submitter = User.findByUsername("testuser")
        submitter.person.userRealName = ATTACK
        MTC model = new MTC(id: 1L, name: ATTACK, submissionId: "MODEL1",
                format: new MFTC(identifier: "SBML", name: "SBML", formatVersion: "L3V1"),
                publication: new PTC(title: ATTACK, synopsis: ATTACK, link: ATTACK,
                        linkProvider: new PLPTC(linkType: "DOI")))

        when:
        notificationService.modelCreated([model: model, user: submitter,
                emails: ["curators@example.com", "submitter@example.com"]])

        then:
        sent*.to == ["curators@example.com", "submitter@example.com"]
        sent.every { !it.html.contains("<img") && it.html.contains("&lt;img") }
        and: "the markup that the message itself builds is kept"
        sent.first().html.contains("<br/>Title:<br/>&emsp;&lt;img")
        sent.first().html.contains("DOI:<br/>&emsp;&lt;img")
        sent.last().html.contains("<strong>Model ToolBox</strong>")
    }

    void "the publication request and citation reminder emails show user values as text"() {
        given:
        User submitter = User.findByUsername("testuser")
        submitter.person.userRealName = ATTACK
        RTC revision = new RTC(revisionNumber: 1, name: ATTACK, model: new MTC(submissionId: "MODEL1"))

        when:
        notificationService.modelSubmitForPublication([revision: revision, user: submitter, perms: []])

        List<Map> toCurators = sent.findAll {
            it.to == (notificationService.grailsApplication.config.jummp.model.curators.mailinglist as String)
        }
        List<Map> toSubmitter = sent.findAll { it.to == submitter.email }

        then:
        sent.every { !it.html.contains("<img") }
        toCurators.size() == 1
        toCurators.first().html.contains("&lt;img")
        toSubmitter.size() == 1
        toSubmitter.first().html.contains("&lt;img")
        sent.any { it.html.contains("&lt;img") && it.html.contains("<br/><br/>Thank you for your collaboration.") }
    }

    void "the citation reminder greets the submitter, names the model and links to this server"() {
        given:
        User submitter = User.findByUsername("testuser")
        submitter.person.userRealName = "Ada Lovelace"
        RTC revision = new RTC(revisionNumber: 1, name: "A model", model: new MTC(submissionId: "MODEL1"))
        String serverURL = notificationService.grailsApplication.config.grails.serverURL

        when:
        notificationService.modelSubmitForPublication([revision: revision, user: submitter, perms: []])
        String reminder = sent.find { it.to == submitter.email }.html

        then:
        reminder.contains("<p>Dear Ada Lovelace,")
        reminder.contains("assigned the identifier MODEL1.")
        reminder.contains("<a href=\"${serverURL}\" ")
        !reminder.contains("ebi.ac.uk")
    }

    void "the update notification shows each change as text on its own line"() {
        given:
        MTC model = new MTC(name: ATTACK, submissionId: "MODEL1")
        RTC revision = new RTC(revisionNumber: 2, model: model)
        revision.grailsApplication = notificationService.grailsApplication
        Model domainModel = new Model(vcsIdentifier: "test-escape/", submissionId: "MODEL1")
        domainModel.addToRevisions(new Revision(model: domainModel, vcsId: "abc123", revisionNumber: 2,
                owner: User.findByUsername("testuser"), minorRevision: false, name: "", description: "", comment: "",
                uploadDate: new Date(), format: ModelFormat.findByIdentifierAndFormatVersion("UNKNOWN", "*")))
        domainModel.save(flush: true, failOnError: true)
        model.id = domainModel.id

        when:
        notificationService.modelUpdate([model: model, revision: revision, user: User.findByUsername("testuser"),
                update: ["first <b>change</b>", "second change", "Added file USER_REALNAME.xml"], perms: []])
        Notification stored = Notification.findByNotificationType(NT.VERSION_CREATED)

        then:
        !stored.body.contains("<img")
        stored.body.contains("first &lt;b&gt;change&lt;/b&gt;<br/>second change")
        stored.body.contains("Added file USER&#95;REALNAME.xml")
    }

    void "markup in the recipient's name is not interpreted in the email"() {
        given:
        User admin = User.findByUsername("admin")
        admin.person.userRealName = ATTACK
        admin.person.save(flush: true, failOnError: true)
        Notification notification = new Notification(title: "[BioModels] A title", body: "<p>Dear USER_REALNAME</p>",
                notificationType: NT.PUBLISH, sender: User.findByUsername("testuser"), dateCreated: new Date())
        notification.save(flush: true, failOnError: true)

        when:
        notificationService.sendNotificationToUser(admin, notification)

        then:
        sent.size() == 1
        !sent.first().html.contains("<img")
        sent.first().html.contains("<p>Dear &lt;img")
    }

    void "a body that only just fits is delivered to every recipient, whatever the length of their names"() {
        given:
        List<User> recipients = ["admin", "curator"].collect { String username ->
            User user = User.findByUsername(username)
            user.person.userRealName = "Alexandra O'Brien-Montgomery of ${username}".toString()
            user.person.save(flush: true, failOnError: true)
            user
        }
        String body = "<p>Dear USER_REALNAME</p>".padRight(1024, "x")
        Notification notification = new Notification(title: "[BioModels] A title", body: body,
                notificationType: NT.PUBLISH, sender: User.findByUsername("testuser"), dateCreated: new Date())

        when:
        notificationService.sendNotification(null, notification, recipients as Set)
        sessionFactory.currentSession.flush()
        sessionFactory.currentSession.clear()

        then: "both are told, and each email carries its own recipient's name"
        Notification stored = Notification.get(notification.id)
        stored.body == body
        NU.countByNotification(stored) == 2
        sent.size() == 2
        ["admin", "curator"].every { String username ->
            sent.count { it.html.contains("O&apos;Brien-Montgomery of ${username}</p>".toString()) } == 1
        }
    }

    void "text that starts with the server address is shortened like any other"() {
        given:
        String address = notificationService.serverURL

        when:
        notificationService.feedback2Admin([star: 5, email: "visitor@example.com",
                comment: "${address} " + '"' * 980, user: User.findByUsername("testuser")])
        Notification stored = Notification.findByNotificationType(NT.FEEDBACK_ARRIVED)

        then:
        stored != null
        stored.body.length() <= 1024
        stored.body.endsWith("\u2026")
    }

    void "a long model name that starts with the server address does not stop a notification"() {
        given:
        MTC model = new MTC(name: notificationService.serverURL + '"' * 150, submissionId: "MODEL1")

        when:
        notificationService.modelDelete([model: model, user: User.findByUsername("testuser"), perms: []])
        Notification stored = Notification.findByNotificationType(NT.DELETED)

        then: "the name is shortened and the addresses are whole"
        stored != null
        stored.body.length() <= 1024
        stored.body.contains("href=\"${notificationService.serverURL}/user\"")
        stored.body.contains("href=\"${notificationService.serverURL}\"")
    }

    @Timeout(20)
    void "a long list of changes is cut to whole lines and the rest are counted"() {
        given:
        MTC model = new MTC(name: "A model", submissionId: "MODEL1")
        RTC revision = new RTC(revisionNumber: 2, model: model)
        revision.grailsApplication = notificationService.grailsApplication
        Model domainModel = new Model(vcsIdentifier: "test-changes/", submissionId: "MODEL1")
        domainModel.addToRevisions(new Revision(model: domainModel, vcsId: "abc123", revisionNumber: 2,
                owner: User.findByUsername("testuser"), minorRevision: false, name: "", description: "", comment: "",
                uploadDate: new Date(), format: ModelFormat.findByIdentifierAndFormatVersion("UNKNOWN", "*")))
        domainModel.save(flush: true, failOnError: true)
        model.id = domainModel.id

        when:
        notificationService.modelUpdate([model: model, revision: revision, user: User.findByUsername("testuser"),
                update: changes, perms: []])
        Notification stored = Notification.findByNotificationType(NT.VERSION_CREATED)
        int shown = changes.takeWhile { stored.body.contains(it) }.size()

        then:
        stored != null
        stored.body.length() <= 1024
        stored.body.contains("Further changes not shown: ${changes.size() - shown}")
        stored.body.contains("A model")
        changes.take(shown).every { stored.body.contains(it) }

        where:
        changes << [(10..40).collect { "MODEL FILES: Added file number-${it}.xml".toString() },
                    ["MODEL FILES: Added file " + "a" * 1000],
                    (10000..29999).collect { "MODEL FILES: Added file number-${it}.xml".toString() }]
    }

    void "shortening a value does not cut an emoji in half"() {
        when:
        notificationService.feedback2Admin([star: 1, email: "visitor@example.com",
                comment: prefix + "\uD83D\uDE00" * 600, user: User.findByUsername("testuser")])
        String body = Notification.findByNotificationType(NT.FEEDBACK_ARRIVED).body

        then: "the character before the ellipsis is the second half of an emoji"
        body.length() <= 1024
        body.endsWith("\uDE00\u2026")

        where: "one of the two prefixes puts the limit in the middle of an emoji"
        prefix << ["", "a"]
    }

    void "the deletion, access and export notifications show user values as text"() {
        given:
        MTC model = new MTC(name: ATTACK, submissionId: "MODEL1")
        Map body = [model: model, user: User.findByUsername("testuser"), grantedTo: User.findByUsername("curator"),
                perms: []]

        when:
        send(notificationService, body)

        then:
        !sent.isEmpty()
        sent.every { !it.html.contains("<img") && it.html.contains("&lt;img") }

        where:
        send << [
                { service, Map data -> service.modelDelete(data) },
                { service, Map data -> service.modelReadAccessGranted(data) },
                { service, Map data -> service.modelWriteAccessGranted(data) },
                { service, Map data -> service.notifyOmicsdiExportPending('<img src=x onerror="alert(1)">') }
        ]
    }

    void "the notification page shows a stored unsafe notification without running it"() {
        given: "a notification stored before values were escaped"
        User admin = User.findByUsername("admin")
        [admin, User.findByUsername("testuser")].each { User user ->
            user.person.userRealName = ATTACK
            user.person.save(flush: true, failOnError: true)
        }
        Notification notification = new Notification(title: "Title ${ATTACK}".toString(),
                body: """<p>Dear USER_REALNAME,</p><p><a href="https://www.biomodels.org/user" target="_blank">profile</a>
                    <a href="javascript:alert(2)">bad</a></p>${ATTACK}<script>alert(3)</script>""".toString(),
                notificationType: NT.FEEDBACK_ARRIVED, sender: User.findByUsername("testuser"),
                dateCreated: new Date())
        notification.save(flush: true, failOnError: true)
        NU delivery = new NU(notification: notification, user: admin).save(flush: true, failOnError: true)

        when:
        String html = groovyPageRenderer.render(template: "/notification/messages",
                plugin: "jummp-plugin-web-application", model: [notifications: [delivery]]).toString()

        then: "the page was rendered, with the title as text"
        html.contains("Title &lt;img")

        and:
        !html.contains("<img")
        !html.contains("<script")
        !html.contains('href="javascript')
        html.contains('href="https://www.biomodels.org/user"')
        html.contains("<p>Dear &lt;img")
        and: "the sender's name is text too"
        html.contains("<td>&lt;img")
    }
}
