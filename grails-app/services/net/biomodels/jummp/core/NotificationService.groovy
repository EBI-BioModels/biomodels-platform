/**
* Copyright (C) 2010-2022 EMBL-European Bioinformatics Institute (EMBL-EBI),
* Deutsches Krebsforschungszentrum (DKFZ)
*
* This file is part of Jummp.
*
* Jummp is free software; you can redistribute it and/or modify it under the
* terms of the GNU Affero General Public License as published by the Free
* Software Foundation; either version 3 of the License, or (at your option) any
* later version.
*
* Jummp is distributed in the hope that it will be useful, but WITHOUT ANY
* WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR
* A PARTICULAR PURPOSE. See the GNU Affero General Public.
*
* You should have received a copy of the GNU Affero General Public License along
* with Jummp; if not, see <http://www.gnu.org/licenses/agpl-3.0.html>.
*
* Additional permission under GNU Affero GPL version 3 section 7
*
* If you modify Jummp, or any covered work, by linking or combining it with
* Apache Commons, Perf4j (or a modified version of that library), containing parts
* covered by the terms of Apache License v2.0, the licensors of this
* Program grant you additional permission to convey the resulting work.
* {Corresponding Source for a non-source form of such a combination shall
* include the source code for the parts of Apache Commons, Perf4j used as well as
* that of the covered work.}
**/





package net.biomodels.jummp.core

import grails.transaction.Transactional
import net.biomodels.jummp.core.model.ModelFormatTransportCommand as MFTC
import net.biomodels.jummp.core.model.ModelTransportCommand as MTC
import net.biomodels.jummp.core.model.PublicationTransportCommand as PTC
import net.biomodels.jummp.core.model.RevisionTransportCommand as RTC
import net.biomodels.jummp.model.Revision
import net.biomodels.jummp.plugins.security.Role
import net.biomodels.jummp.plugins.security.User
import net.biomodels.jummp.plugins.security.UserRole
import net.biomodels.jummp.utils.NotificationHtml
import net.biomodels.jummp.webapp.Notification
import net.biomodels.jummp.webapp.NotificationType as NT
import net.biomodels.jummp.webapp.NotificationTypePreferences as NTPs
import net.biomodels.jummp.webapp.NotificationUser as NU
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.InitializingBean
import org.springframework.context.i18n.LocaleContextHolder as LCH
import org.springframework.security.access.prepost.PreAuthorize

/**
 * Service asynchronously called by Camel plugin, in response to various messages.
 * Sends notifications to users.
 *
 * @author Raza Ali <raza.ali@ebi.ac.uk>
 * @author Mihai Glonț <mihai.glont@ebi.ac.uk>
 * @author Tung Nguyen <tung.nguyen@ebi.ac.uk>
 * @date 20160330
 */
@Transactional
class NotificationService implements InitializingBean {
    private static final Logger logger = LoggerFactory.getLogger(NotificationService.class)
    /** The size of the notification.body column. */
    private static final int MAX_BODY_LENGTH = 1024
    /** Values are not shortened below this many characters. */
    private static final int MIN_VALUE_LENGTH = 20

    def grailsApplication
    def mailingService
    def springSecurityService
    def messageSource

    String serverURL

    void sendConfirmationOrNotificationEmail(final String emailFrom, final String emailTo,
                                             final String emailSubject, final String emailBody,
                                             final String emailReplyTo = null) {
        mailingService.send([to: emailTo, from: emailFrom, subject: emailSubject,
                             html: wrapInHtmlTemplate(emailBody), replyTo: emailReplyTo ?: null])
    }

    private String wrapInHtmlTemplate(String content) {
        mailingService.wrapHtml(content, [showMaintainer: true])
    }

    /**
     * Stores a notification and delivers it to the watchers.
     *
     * The body is HTML, so every body parameter is escaped, except those whose positions are listed in
     * {@code htmlParams}: the caller must have built these as safe HTML. The title is plain text.
     *
     * A body that is too long is shortened. The positions of the addresses that the caller built itself are listed in
     * {@code urlParams} so that they stay whole. A value made of several lines, each already safe HTML, is given in
     * {@code lineParams} under its position; lines that do not fit are counted instead of shown.
     */
    void useGenericNotificationStructure(String notificationTitle,
                                         String[] titleParams, String notificationBody, String[] bodyParams,
                                         NT type, User sender, Set<User> watchers, MTC model,
                                         List<Integer> htmlParams = [], List<Integer> urlParams = [],
                                         Map<Integer, List<String>> lineParams = [:]) {
        Notification notification = new Notification()
        notification.title = "[BioModels] ${messageSource.getMessage(notificationTitle, titleParams, null)}"
        notification.body = buildBody(notificationBody, bodyParams, htmlParams, urlParams, lineParams)
        notification.notificationType = type
        notification.sender = sender
        notification.dateCreated = new Date()
        if (watchers.contains(notification.sender)) {
            watchers.remove(notification.sender)
        }
        sendNotification(model, notification, watchers)
    }

    /**
     * Builds a body to fit in {@link Notification#body}. Escaping makes values longer, and a body that is too long
     * would not be saved, so nobody would be told. Until the body fits, whichever takes the most room is reduced:
     * a value is shortened, or the last line shown of a value with several lines is left out. HTML parameters and
     * addresses are left whole, so the body stays too long if nothing else can be reduced. Which values are addresses
     * depends on their positions only: what a value holds cannot protect it from shortening.
     */
    private String buildBody(final String code, final String[] params, final List<Integer> htmlParams,
                             final List<Integer> urlParams, final Map<Integer, List<String>> lineParams) {
        List<Integer> lengths = params.collect { it?.length() ?: 0 }
        // lines beyond what could ever fit are not tried one by one, as a request can send thousands of them
        Map<Integer, Integer> shown = lineParams.collectEntries { Integer i, List<String> lines ->
            [(i): countThatCouldFit(lines)]
        }
        List<Integer> safeParams = htmlParams + (lineParams.keySet() as List<Integer>)
        while (true) {
            String[] values = new String[params.length]
            params.eachWithIndex { String param, int i ->
                values[i] = lengths[i] < (param?.length() ?: 0) ? shorten(param, lengths[i]) : param
            }
            lineParams.each { Integer i, List<String> lines -> values[i] = joinLines(lines, shown[i]) }
            String body = messageSource.getMessage(code, escapeParams(values, safeParams), null)
            int excess = body.length() - MAX_BODY_LENGTH
            if (excess <= 0) {
                return body
            }
            List<Integer> candidates = (0..<params.length).findAll { int i ->
                lengths[i] > MIN_VALUE_LENGTH && !safeParams.contains(i) && !urlParams.contains(i)
            }
            Integer longest = candidates ? candidates.max { int i -> NotificationHtml.escape(values[i]).length() } : null
            Integer list = shown.findAll { it.value > 0 }.keySet().max { Integer i -> values[i].length() }
            if (list != null &&
                    (longest == null || values[list].length() >= NotificationHtml.escape(values[longest]).length())) {
                shown[list] = shown[list] - 1
            } else if (longest != null) {
                // one character can take up to six once escaped, so this never cuts much more than needed
                lengths[longest] = Math.max(MIN_VALUE_LENGTH, lengths[longest] - Math.max(1, excess.intdiv(6)))
            } else {
                return body
            }
        }
    }

    /** Cuts a value to at most {@code length} characters, which must be at least one, and marks the cut. */
    private static String shorten(final String value, final int length) {
        // a character outside the basic plane, such as an emoji, takes two places and must not be cut in half
        int end = Character.isHighSurrogate(value.charAt(length - 1)) ? length - 1 : length
        value.substring(0, end) + "\u2026"
    }

    private static int countThatCouldFit(final List<String> lines) {
        int length = 0
        int count = 0
        while (count < lines.size() && length + lines[count].length() <= MAX_BODY_LENGTH) {
            length += lines[count++].length()
        }
        count
    }

    private String joinLines(final List<String> lines, final int shown) {
        if (shown == lines.size()) {
            return lines.join("<br/>")
        }
        String note = messageSource.getMessage("notification.model.updated.moreChanges",
                [(lines.size() - shown).toString()] as String[], null)
        (lines.take(shown) + [note]).join("<br/>")
    }

    private static String[] escapeParams(final String[] params, final List<Integer> htmlParams = []) {
        List<String> escaped = []
        params.eachWithIndex { String param, int i ->
            // a value must not be able to bring in the placeholder that is later replaced with the recipient's name
            escaped << (htmlParams.contains(i) ? param :
                    NotificationHtml.escape(param)?.replace("USER_REALNAME", "USER&#95;REALNAME"))
        }
        escaped as String[]
    }

    Set<User> getNotificationRecipients(def permissionsMap) {
        def writeAccessList = permissionsMap.findAll { ptc -> ptc.write }
        Set<User> recipients = writeAccessList.collect { User.get(it.id as Long) } as Set<User>

        // Curators and admins are granted access to a model via a *role*-based ACE
        // (aclUtilService.addPermission(model, "ROLE_CURATOR"/"ROLE_ADMIN", ...), see
        // ModelService's model-creation code), not a per-user one - so permissionsMap
        // (built by ModelService.getPermissionsMap(), which explicitly skips
        // GrantedAuthoritySid entries) never contains them at all, regardless of mail
        // preference. Resolve them by role instead, the same way
        // notifyOmicsdiExportPending() already does for admins. This also replaces the
        // previous hardcoded lookup of the single literal "administrator" account, which
        // missed every other ROLE_ADMIN user.
        ["ROLE_CURATOR", "ROLE_ADMIN"].each { String authority ->
            Role role = Role.findByAuthority(authority)
            if (role) {
                recipients.addAll(UserRole.findAllByRole(role).collect { it.user })
            }
        }
        recipients
    }

    NTPs getPreference(User user, NT type) {
        NTPs pref = NTPs.findByUserAndNotificationType(user, type)
        if (!pref) {
            pref = NTPs.getDefault(user, type)
        }
        return pref
    }

    boolean updatePreferences(List<NTPs> preferences) {
        User user = preferences.first().user
        boolean success = true
        preferences.each { updated ->
            NTPs existing = getPreference(user, updated.notificationType)
            if (existing.sendMail != updated.sendMail || existing.sendNotification != updated.sendNotification) {
                existing.sendMail = updated.sendMail
                existing.sendNotification = updated.sendNotification
                if (!existing.save(flush: true)) {
                    success = false
                    logger.error "Failed to update notification preferences ${existing} for user ${user}"
                }
            }
        }
        success
    }

    /**
     * Initialises all options of receiving push notifications or emails for a specific user
     * @param user a {@link User} indicating the specific user
     * @param preferences a{@link List} of all {@link NTPs} indicating the preferences
     * @return true|false
     */
    boolean initialisePreferences(final User user, final List<NTPs> preferences) {
        boolean success = true
        List<String> errors = []
        for (NTPs ntp in preferences) {
            def r = ntp.save(flush: true)
            if (!r) {
                success = false
                errors.add("""Failed to create a new notification preferences ${ntp} for user ${user?.username}, \
caused by ${ntp?.errors?.toString()}""")
            }
        }
        if (!success) {
            errors.each {
                logger.error(it)
            }
        }
        success
    }

    void sendNotificationToUser(User user, Notification notification) {
        // The stored body keeps the placeholder, which the notification page replaces for each viewer. Putting the name
        // into the saved notification could make it longer than the column, and every delivery would be rolled back.
        final String emailBody = notification.body.replace("USER_REALNAME",
                NotificationHtml.escape(user.person.userRealName ?: user.username))
        NTPs pref = getPreference(user, notification.notificationType)
        if (pref.sendMail) {
            final String emailFrom = grailsApplication.config.jummp.security.registration.email.sender
            final String emailTo = user.email
            try {
                sendConfirmationOrNotificationEmail(emailFrom, emailTo, notification.title, emailBody)
            } catch (Exception e) {
                logger.warn("Skipped notification email to ${emailTo}: ${e.message}")
            }
        }
        if (pref.sendNotification) {
            NU userNotify = new NU(notification: notification, user: user)
            if (!userNotify.save(flush: true)) {
                logger.error "Was not able to deliver notification ${userNotify.errors.allErrors}"
            }
        }
    }

    void sendNotification(MTC model, Notification notification, Set<User> watchers) {
        if (!notification.save(flush: true)) {
            logger.error("Notification $notification for users $watchers was not persisted due to ${notification.errors.inspect()}")
        } else {
            watchers.each { sendNotificationToUser(it, notification) }
        }
    }

    void modelCreated(def body) {
        MTC model = body.model
        String serverURL = grailsApplication.config.grails.serverURL
        String modelLink = "${serverURL}/${model.submissionId}"
        User submitter = body.user
        String submitterRealName = submitter.person.userRealName
        String submitterEmail = submitter.email
        String adminEmail = grailsApplication.config.jummp.security.registration.email.adminAddress
        String emailFrom = grailsApplication.config.jummp.security.registration.email.sender
        String emailSubject
        String emailBody

        /* email notification to the curators' mailing list */
        String curatorMailingList = body.emails[0] as String
        if (!curatorMailingList) {
            curatorMailingList = adminEmail
            logger.debug("Missing the curator mailing list in the configuration file!")
        }
        if (curatorMailingList) {
            emailSubject = messageSource.getMessage("notification.model.created.emailToCurator.subject",
                [model.id.toString(), model.submissionId] as String[], null)
            MFTC formatTC = model.format
            String format = "${formatTC.identifier} (${formatTC.name}) (version: ${formatTC.formatVersion})"
            String submitterInfo = "${submitterRealName} (${submitterEmail})"
            PTC ptc = model.publication
            String pubData = ptc ? ptc.prettierPrint() : "&emsp;not yet published"
            GregorianCalendar cal = new GregorianCalendar()
            String submissionTime = cal.getTime().toGMTString()
            String[] args = [model.id.toString(), model.name, model.submissionId, format,
                             submitterInfo, pubData, submissionTime, modelLink]
            // {5}, the publication details, is HTML with its values already escaped
            emailBody = messageSource.getMessage("notification.model.created.emailToCurator.body",
                    escapeParams(args, [5]), null)
            sendConfirmationOrNotificationEmail(emailFrom, curatorMailingList, emailSubject, emailBody)
        }
        /* email notification to the submitter */
        String emailTo = body.emails[1] ?: submitterEmail
        if (emailTo) {
            emailSubject = messageSource.getMessage("notification.model.created.emailToSubmitter.subject",
                [model.submissionId] as String[], null)
            String salutation = submitterRealName ?: "submitter"
            // retrieve the message codes and populate the arguments to them according to two cases
            // 1. the submission was provided the publication
            // 2. the submission wasn't added the publication
            // So that we can add a custom message to suggest citing BioModels if the manuscript is peer-reviewing.
            String withPubMsgCode = "notification.model.created.emailToSubmitter.body.withPublicationProvided"
            String noPubMsgCode = "notification.model.created.emailToSubmitter.body.noPublicationProvided"
            String withPubProvided = messageSource.getMessage(withPubMsgCode, [] as String[], null)
            String noPubProvided = messageSource.getMessage(noPubMsgCode,
                    escapeParams([model.submissionId] as String[]), null)
            String pubInfo = model.publication ? withPubProvided : noPubProvided
            String[] args = [salutation, model.name, model.submissionId, pubInfo, modelLink, curatorMailingList]
            // {3}, how to request publication, is HTML taken from the messages above
            emailBody = messageSource.getMessage("notification.model.created.emailToSubmitter.body",
                    escapeParams(args, [3]), null)

            sendConfirmationOrNotificationEmail(emailFrom, emailTo, emailSubject, emailBody)
        }
    }

    void modelPublished(def body) {
        RTC rev  = body.revision as RTC
        String notifyTitle = "notification.model.published.title"
        String notifyBody = "notification.model.published.body"
        User user = body.user as User
        Set<User> receipts = getNotificationRecipients(body.perms)
        final String modelURL = rev.url()
        useGenericNotificationStructure(notifyTitle, [rev.name] as String[],
            notifyBody, [rev.name, user.username, modelURL, "${serverURL}/user", serverURL] as String[],
            NT.PUBLISH, user, receipts, rev.model, [], [2, 3, 4])
    }

    void modelReadAccessGranted(def body) {
        MTC model  = body.model as MTC
        String notifyTitle = "notification.model.read.granted.title"
        String notifyBody = "notification.model.read.granted.body"
        User user = body.user as User
        User grantedTo = body.grantedTo
        Set<User> receipts = getNotificationRecipients(body.perms)
        useGenericNotificationStructure(notifyTitle, [model.name] as String[], notifyBody ,
            [model.name, user.username, grantedTo.username, model.url(), "${serverURL}/user", serverURL] as String[],
            NT.ACCESS_GRANTED, user, receipts, model, [], [3, 4, 5])

        notifyTitle = "notification.model.read.grantedTo.title"
        notifyBody = "notification.model.read.grantedTo.body"
        receipts = [grantedTo]
        useGenericNotificationStructure(notifyTitle, [model.name] as String[], notifyBody,
            [model.name, user.username, model.url(), "${serverURL}/user", serverURL] as String[],
            NT.ACCESS_GRANTED_TO, user, receipts, model, [], [2, 3, 4])
    }

    void modelWriteAccessGranted(def body) {
        MTC model  = body.model as MTC
        String notifyTitle = "notification.model.write.granted.title"
        String notifyBody = "notification.model.write.granted.body"
        User user = body.user as User
        User grantedTo = body.grantedTo
        Set<User> watchers = getNotificationRecipients(body.perms) - [user]
        useGenericNotificationStructure(notifyTitle, [model.name] as String[], notifyBody,
            [model.name, user.username, grantedTo.username, model.url(), "${serverURL}/user", serverURL] as String[],
            NT.ACCESS_GRANTED, user, watchers , model, [], [3, 4, 5])

        notifyTitle = "notification.model.write.grantedTo.title"
        notifyBody = "notification.model.write.grantedTo.body"
        watchers = [grantedTo] as Set
        useGenericNotificationStructure(notifyTitle, [model.name] as String[], notifyBody,
            [model.name, user.username, model.url(), "${serverURL}/user", serverURL] as String[],
            NT.ACCESS_GRANTED_TO, user, watchers, model, [], [2, 3, 4])
    }

    int unreadNotificationCount() {
        User notificationsFor = User.findByUsername(springSecurityService.authentication.name)
        def notifications = NU.findAllNotNotificationSeenByUser(notificationsFor)
        if (notifications) {
            return notifications.size()
        }
        return 0
    }

    @PreAuthorize("isAuthenticated()")
    def getNotificationPermissions(String username) {
        User notificationsFor = User.findByUsername(username)
        def retval = []
        NT.values().each {
            retval.add(getPreference(notificationsFor, it))
        }
        return retval
    }

    @PreAuthorize("isAuthenticated()")
    def list(String username, int maxSize = -1) {
        User notificationsFor = User.findByUsername(username)
        def notifications = NU.findAllByUser(notificationsFor).reverse()
        if (maxSize == -1 || notifications.size() < maxSize) {
            return notifications
        }
        return notifications[0..maxSize-1]
    }

    void markAsRead(def msgID, String username) {
        if (msgID && username) {
            Notification notification = Notification.get(msgID)
            User notificationsFor = User.findByUsername(username)
            NU notificationUser = NU.findByNotificationAndUser(notification, notificationsFor)
            notificationUser.setNotificationSeen(true)
            notificationUser.save(flush: true)
        }
    }

    void modelDelete(def body) {
        MTC model  = body.model as MTC
        String notifyTitle = "notification.model.deleted.title"
        String notifyBody = "notification.model.deleted.body"
        User user = body.user as User
        useGenericNotificationStructure(notifyTitle, [model.name] as String[], notifyBody,
            [model.name, user.username, "${serverURL}/user", serverURL] as String[],
            NT.DELETED, user, getNotificationRecipients(body.perms), model, [], [2, 3])
    }

    /**
     * Sending a notification to the submitter, curators, and administrators when a revision
     * is deleted from a model's history (either a mid-history minor revision, or the latest
     * revision) - see ModelController.deleteRevision.
     * @param body
     */
    void revisionDeleted(def body) {
        MTC model = body.model as MTC
        RTC revision = body.revision as RTC
        User user = body.user as User
        String notifyTitle = "notification.revision.deleted.title"
        String notifyBody = "notification.revision.deleted.body"
        String modelLink = "${serverURL}/${model.submissionId}"
        String revisionNumber = revision.revisionNumber.toString()
        Set<User> recipients = getNotificationRecipients(body.perms)
        // The revision's own submitter is granted permissions on the revision's own ACL, not
        // the model's (see ModelService.doUpdatePermissions), so getNotificationRecipients()
        // above - which only reads the model's ACL - can miss them entirely unless they also
        // happen to hold model-level access (e.g. as the model's original creator). Add them
        // explicitly so the person whose revision was just deleted always hears about it.
        Revision domainRevision = Revision.get(revision.id)
        if (domainRevision?.owner) {
            recipients.add(domainRevision.owner)
        }
        useGenericNotificationStructure(notifyTitle, [model.name, revisionNumber] as String[],
            notifyBody, [model.name, revisionNumber, user.username, modelLink, "${serverURL}/user", serverURL] as String[],
            NT.REVISION_DELETED, user, recipients, model, [], [3, 4, 5])
    }

    /**
     * Sending a notification to the subscribers when the model is updated.
     * @param body
     */
    void modelUpdate(def body) {
        MTC model  = body.model as MTC
        RTC revision = body.revision as RTC
        List<String> updates = escapeParams(body.update.collect { it as String } as String[]) as List<String>
        User user = body.user as User
        String notifyTitle = "notification.model.updated.title"
        String notifyBody = "notification.model.updated.body"
        Set<User> recipients = getNotificationRecipients(body.perms)
        String tmp = recipients.collect { User u ->
            "${u.username} (${u.person.userRealName})"
        }.toString()
        logger.debug("People will receive the notification: ${tmp}")
        useGenericNotificationStructure(notifyTitle, [model.name] as String[],
            notifyBody, [revision.url(), model.name, user.username, null, "${serverURL}/user", serverURL] as String[],
            NT.VERSION_CREATED, user, recipients, model, [], [0, 4, 5], [3: updates])
    }

    void modelSubmitForPublication(def body) {
        RTC revision = body.revision as RTC
        MTC model = revision.model
        User user = body.user as User
        String notificationTitle = "notification.model.sub4pub.title"
        String subjectPrefix = model.publication ? "Publication Request" : "Pre-publication Request"
        String[] titleParams = [subjectPrefix, model.submissionId, revision.name] as String[]
        String notificationBody = "notification.model.sub4pub.body"
        String serverURL = grailsApplication.config.grails.serverURL
        String modelLink = "${serverURL}/${revision.identifier()}"
        String prePubCode = "notification.model.sub4pub.body.prePublishText"
        String prePublishText = model.publication ? "" : messageSource.getMessage(prePubCode, [] as String[], LCH.getLocale())
        String[] bodyParams = [modelLink, revision?.name, prePublishText, user?.person?.userRealName, user.email] as String[]
        Set<User> watchers = getNotificationRecipients(body.perms)
        // {2}, the text shown before publication, is HTML taken from the messages
        List<Integer> htmlParams = [2]
        // send a notification message to the members of the curator group
        useGenericNotificationStructure(notificationTitle, titleParams,
            notificationBody, bodyParams, NT.SUBMIT_FOR_PUBLICATION, user, watchers, model, htmlParams, [0])
        // send an email to biomodels' cura mailing list
        String curatorsEmail = grailsApplication.config.jummp.model.curators.mailinglist as String
        String senderAddr    = grailsApplication.config.jummp.security.registration.email.sender as String
        String emailSubject  = messageSource.getMessage(notificationTitle, titleParams, LCH.getLocale())
        String emailBody     = messageSource.getMessage(notificationBody, escapeParams(bodyParams, htmlParams),
                LCH.getLocale())
        sendConfirmationOrNotificationEmail(senderAddr, curatorsEmail, emailSubject, emailBody, user.email)

        // send a citation reminder email to the submitter
        notificationTitle = "biomodels.howtoCiteUs.reminder.title"
        emailSubject = messageSource.getMessage(notificationTitle, [] as String[], LCH.getLocale())
        notificationBody = "biomodels.howtoCiteUs.reminder.content"
        bodyParams = [serverURL, user?.person?.userRealName ?: user.username, model.submissionId]
        emailBody = messageSource.getMessage(notificationBody, escapeParams(bodyParams),
                LCH.getLocale())
        sendConfirmationOrNotificationEmail(senderAddr, user.email, emailSubject, emailBody, curatorsEmail)
    }

    void feedback2Admin(def body) {
        User user = body.user as User
        if (!user) {
            user = User.findByUsername("anonymous")
        }
        String receiverRolesSetting  = grailsApplication.config.jummp.feedback.receiver.roles
        List<String> rolesSetting = receiverRolesSetting.split(",").collect {
            it.trim()
        }
        List<Role> roles = Role.findAllByAuthorityInList(rolesSetting)
        List<UserRole> userRoles = UserRole.findAllByRoleInList(roles)
        List<User> observers = userRoles.collect {
            it.user
        }
        Set<User> watchers = new HashSet<User>(observers)
        String notifTitle = "notification.jummp.feedback.title"
        String notifBody = "notification.jummp.feedback.body"
        useGenericNotificationStructure(notifTitle, [body.star] as String[], notifBody,
            [body.star, body.email, body.comment] as String[], NT.FEEDBACK_ARRIVED, user, watchers, null)
    }

    /**
     * Raised once a day by {@link net.biomodels.jummp.plugins.omicsdi.OmicsdiGitExportJob} when it
     * finds Model/Revision activity since the last completed OmicsDI export. Emails the configured
     * address(es) - {@code jummp.omicsdi.export.notify.email}, falling back to
     * {@code jummp.security.registration.email.adminAddress} - and raises an in-app notification for
     * every {@code ROLE_ADMIN} user.
     *
     * @param activitySince the timestamp the export-dirty flag was last set, or {@code null}
     */
    void notifyOmicsdiExportPending(String activitySince) {
        String[] bodyParams = [activitySince ?: "an earlier point", serverURL] as String[]
        String emailBody = messageSource.getMessage(
                "notification.omicsdi.exportPending.body", escapeParams(bodyParams), LCH.getLocale())
        String subject = "[BioModels] " + messageSource.getMessage(
                "notification.omicsdi.exportPending.title", [] as String[], LCH.getLocale())
        String from = grailsApplication.config.jummp.security.registration.email.sender

        def configured = grailsApplication.config.jummp.omicsdi.export.notify.email
        String recipients = (configured instanceof ConfigObject) ? null : configured?.toString()?.trim()
        if (!recipients) {
            recipients = grailsApplication.config.jummp.security.registration.email.adminAddress
        }
        (recipients?.split(",") ?: [] as String[]).collect { it.trim() }.findAll { it }.each { String addr ->
            try {
                sendConfirmationOrNotificationEmail(from, addr, subject, emailBody)
            } catch (Exception e) {
                logger.warn("OmicsDI export-pending email to ${addr} failed: ${e.message}")
            }
        }

        Role adminRole = Role.findByAuthority("ROLE_ADMIN")
        Set<User> admins = adminRole ?
                (UserRole.findAllByRole(adminRole).collect { it.user } as Set) : ([] as Set)
        if (!admins) {
            logger.warn("No ROLE_ADMIN users; OmicsDI export-pending in-app notification skipped.")
            return
        }
        User sender = User.findByUsername("administrator") ?: admins.first()
        useGenericNotificationStructure(
                "notification.omicsdi.exportPending.title", [] as String[],
                "notification.omicsdi.exportPending.body", bodyParams,
                NT.OMICSDI_EXPORT_PENDING, sender, admins, null, [], [1])
    }

    @Override
    void afterPropertiesSet() throws Exception {
        serverURL = grailsApplication.config.grails.serverURL
        logger.info("Finished the bean initialisation")
    }
}
