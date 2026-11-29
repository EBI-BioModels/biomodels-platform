package net.biomodels.jummp.core

import spock.lang.Specification
import spock.lang.Unroll

import java.text.MessageFormat

/**
 * Covers JBM-839: the citation reminder email, in every message file that defines it. NotificationService fills it
 * with the server address, the submitter's name and the model identifier, in that order.
 */
class CitationReminderMessageSpec extends Specification {

    @Unroll
    void "#file greets the submitter and names the model"() {
        given:
        Properties messages = new Properties()
        new File("grails-app/i18n/${file}").withReader("UTF-8") { messages.load(it) }

        when:
        String body = MessageFormat.format(messages.getProperty("biomodels.howtoCiteUs.reminder.content"),
                "https://models.example.org", "Ada Lovelace", "MODEL1")

        then:
        body.contains("<p>Dear Ada Lovelace,")
        body.contains("assigned the identifier MODEL1.")

        where:
        file << ["messages.properties", "messages_en_GB.properties", "messages_en_US.properties"]
    }
}
