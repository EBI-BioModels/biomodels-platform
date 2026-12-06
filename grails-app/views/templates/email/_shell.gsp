<%--
  Shared HTML shell for transactional BioModels emails.

  Renders a neutral grey accent bar + white header (the name BioModels and its logo on the right) + white body + grey footer with the funding credit,
  followed by the logos of the funders, used by every HTML email the application sends.
  Callers supply only the inner body.

  Model:
    bodyContent     - raw HTML for the white body panel (required)
    rootUrl         - absolute site URL used in footer links (required)
    staticAssetsUrl - absolute base URL, without a trailing slash, that serves the logos (required)
    footerNote      - raw HTML for the contextual first line of the footer
                      (optional; defaults to the generic "automatically generated" note)

  The logos (the funders' two, and the BioModels one in the header) are small copies made for email, in images/email/ on the production static assets server. Their artwork is dark,
  and mail clients in dark mode darken the page around an image, so the white background is part of each file. They
  wrap one under the other on narrow screens. Many mail clients block
  images, so the funding credit is written out as text as well.

  Colours of the shell are defined here:
    #374151 accent  |  #1F2937 header text  |  #E5E7EB dividers  |  #0F5CB1 links
--%>
<g:set var="siteUrl" value="${rootUrl ?: 'https://www.biomodels.org'}"/>
<div style="background-color:#f4f4f4;margin:0;padding:32px 0;font-family:Arial,Helvetica,sans-serif;color:#333333;">
  <div style="max-width:620px;margin:0 auto;background-color:#ffffff;border-radius:4px;overflow:hidden;box-shadow:0 2px 6px rgba(0,0,0,0.10);">
    <div style="background-color:#374151;height:5px;"></div>
    <div style="background-color:#ffffff;padding:24px 32px 20px;border-bottom:1px solid #E5E7EB;">
      <table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0" style="border-collapse:collapse;">
        <tr>
          <td style="font-size:22px;font-weight:bold;color:#1F2937;letter-spacing:0.5px;vertical-align:middle;">BioModels</td>
          <td align="right" style="vertical-align:middle;width:56px;"><a href="${siteUrl}" style="text-decoration:none;"><img src="${staticAssetsUrl}/images/email/BIOMODELS_logo_white.png"
             width="56" height="56" alt="BioModels" style="display:block;border:0;max-width:100%;height:auto;"/></a></td>
        </tr>
      </table>
    </div>
    <div style="padding:32px;font-size:15px;line-height:1.7;color:#333333;">
      ${raw(bodyContent ?: '')}
    </div>
    <div style="background-color:#f8f8f8;border-top:1px solid #E5E7EB;padding:20px 32px;font-size:12px;color:#555555;line-height:1.6;">
      <g:if test="${footerNote}">${raw(footerNote)}</g:if>
      <g:else>This is an automatically generated email from <a href="${siteUrl}" style="color:#0F5CB1;">BioModels</a> &mdash; replies are not monitored.</g:else>
      <br/><br/>
      BioModels is funded and hosted by the
      <a href="https://www.earlham.ac.uk/" style="color:#0F5CB1;">Earlham Institute</a>, Norwich, UK, and the
      <a href="https://systemsmedicine.pulmonary.medicine.ufl.edu/biomodels/" style="color:#0F5CB1;">Laboratory for Systems Medicine</a>,
      Division of Pulmonary, Critical Care &amp; Sleep Medicine, Department of Medicine, University of Florida,
      Gainesville, USA.
    </div>
    <div style="background-color:#ffffff;border-top:1px solid #E5E7EB;padding:16px 32px;text-align:center;font-size:12px;color:#555555;">
      <a href="https://www.earlham.ac.uk/" style="text-decoration:none;"><img src="${staticAssetsUrl}/images/email/EARLHAM_logo_white.png"
         width="170" height="68" alt="Earlham Institute"
         style="display:inline-block;vertical-align:middle;border:0;margin:8px 16px;max-width:100%;height:auto;"/></a>
      <a href="https://systemsmedicine.pulmonary.medicine.ufl.edu/biomodels/" style="text-decoration:none;"><img src="${staticAssetsUrl}/images/email/UFL_LSM_logo_white.png"
         width="200" height="80" alt="University of Florida Laboratory for Systems Medicine"
         style="display:inline-block;vertical-align:middle;border:0;margin:8px 16px;max-width:100%;height:auto;"/></a>
    </div>
  </div>
</div>
