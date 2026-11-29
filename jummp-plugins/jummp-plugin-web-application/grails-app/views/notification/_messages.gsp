<%@ page import="net.biomodels.jummp.utils.NotificationHtml" %>
<table>
    <thead>
        <th>Sender</th>
        <th>Title</th>
        <th>Sent</th>
    </thead>
    <tbody>
    <g:each status="i" in="${notifications}" var="msg">
        <tr id='msgtitle-${msg.notification.id}' class="titleRow ${ (i % 2) == 0 ? 'even' : 'odd'}">
            <%-- ${} does not encode here (codecs.expression is 'none' in Config.groovy), so encode each value --%>
            <td>${msg.notification.sender.person.userRealName?.encodeAsHTML()}</td>
            <g:if test="${msg.notificationSeen}">
                <td class="msgTitle" data-msgid="${msg.notification.id}" data-seen='${msg.notificationSeen}'>
            </g:if>
            <g:else>
                <td class="msgTitle unseenNotification" data-msgid="${msg.notification.id}" data-seen='${msg.notificationSeen}'>
            </g:else>
                ${msg.notification.title?.encodeAsHTML()}
            </td>
            <td>${msg.notification.dateCreated}</td>
            <tr id='msgbody-${msg.notification.id}' style="display: none;" class="msgbody ${ (i % 2) == 0 ? 'even' : 'odd'}">
                <td colspan="3">
                    <%-- Notification.body is shared by every recipient and is persisted before
                         NotificationService's per-user substitution runs (that only patches an
                         in-memory copy for the outgoing email), so the raw body still has the
                         literal "USER_REALNAME" placeholder - substitute it here with the name
                         of the user actually viewing their own notification list.
                         Bodies stored before JBM-841 may hold unescaped input, hence sanitise(). --%>
                    ${raw(NotificationHtml.sanitise(msg.notification.body.replace('USER_REALNAME',
                            NotificationHtml.escape(msg.user.person.userRealName ?: msg.user.username))))}
                </td>
            </tr>
        </tr>
    </g:each>
    </tbody>
</table>
