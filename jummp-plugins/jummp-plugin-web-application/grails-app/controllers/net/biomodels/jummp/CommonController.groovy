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
 * A PARTICULAR PURPOSE. See the GNU Affero General Public License for more
 * details.
 *
 * You should have received a copy of the GNU Affero General Public License along
 * with Jummp; if not, see <http://www.gnu.org/licenses/agpl-3.0.html>.
 */

package net.biomodels.jummp

import grails.converters.JSON
import grails.converters.XML
import grails.util.Environment
import grails.util.Holders
import net.biomodels.jummp.utils.WebServiceFetcher as WSF
import net.biomodels.jummp.core.constants.BioModels
import net.biomodels.jummp.utils.redis.RedisService
import org.codehaus.groovy.grails.plugins.support.aware.GrailsConfigurationAware

/**
 * Initialised common resources using amid controllers
 *
 * @author <a href="mailto:tung.nguyen@ebi.ac.uk">Tung Nguyen</a>
 */
class CommonController implements GrailsConfigurationAware {
    /** Domains of the BioModels deployments, which serve their own static assets. */
    static final List<String> OWN_DOMAINS = ["biomodels.org", "biomodels.net", "dmscambs.co.uk"]

    static String bmStaticAssetsURL
    static String layout
    static String serverURL
    static String manualURL
    static String theme
    static String deployTarget
    static String PUBLIC_FTP
    static String PUBLIC_FTP_REPO
    static Map COMMON_PROPERTIES = [:]

    def grailsApplication
    def redisService

    @Override
    void setConfiguration(ConfigObject co) {
        layout = "${co.jummp.branding.style}/main"
        grailsApplication = Holders.grailsApplication
        redisService = Holders.grailsApplication.mainContext.getBean("redisService") as RedisService
        manualURL = grailsApplication.config.jummp.context.help.root
        serverURL = grailsApplication.config.grails.serverURL
        deployTarget = "local"
        PUBLIC_FTP = co.jummp.model.ftp.location

        if (serverURL.contains("wwwdev.ebi.ac.uk/biomodels")) {
            deployTarget = "dev"
            PUBLIC_FTP = BioModels.DEV_PUBLIC_FTP
        } else if (Environment.current == Environment.PRODUCTION && serverURL.contains("www.ebi.ac.uk/biomodels")) {
            deployTarget = "prod"
            PUBLIC_FTP = BioModels.PROD_PUBLIC_FTP
        } else if (OWN_DOMAINS.any { serverURL.contains(it) }) {
            // Presumably, biomodels.org and biomodels.net will be the official addresses after the migration
            // Before switching to these domains, we use dmscambs.co.uk temporarily
            deployTarget = "prod"
            // PUBLIC_FTP comes from jummp.model.ftp.location for this deployment
        }
        bmStaticAssetsURL = resolveStaticAssetsURL(co.jummp.web.staticAssets.server, serverURL)
        PUBLIC_FTP_REPO = PUBLIC_FTP ? WSF.addPath(new URI(PUBLIC_FTP), "repository").toString() : ""
        theme = grailsApplication.config.jummp.branding.style
        if (!theme) theme = "default"
        COMMON_PROPERTIES = [
            "bmStaticAssetsURL": bmStaticAssetsURL,
            "layout": layout,
            "manualURL": manualURL,
            "serverURL": serverURL,
            "theme": theme,
            "deployTarget": deployTarget,
            "PUBLIC_FTP": PUBLIC_FTP,
            "PUBLIC_FTP_REPO": PUBLIC_FTP_REPO
        ]
    }

    /**
     * Works out where static assets (logos, icons, documents) are served from.
     *
     * @param configured the setting jummp.web.staticAssets.server, empty when it is not set
     * @param serverURL the address of this application, empty when jummp.server.url is not set
     * @return the base URL without a trailing slash
     */
    static String resolveStaticAssetsURL(def configured, def serverURL) {
        String url = configured ? configured.toString().trim().replaceAll('/+$', '') : ""
        if (url) {
            return url
        }
        String server = serverURL ? serverURL.toString() : ""
        String root = OWN_DOMAINS.any { server.contains(it) } ? server : BioModels.BM_ROOT_URL
        "${root.replaceAll('/+$', '')}/static-assets"
    }

    protected handleRestApi(final Map resultMap) {
        // PageFragmentCachingFilter throws a NPE for unsupported format parameter values
        if (!(response.format in ['json', 'xml'])) {
            render view: '/errors/error415', status: 415
            return
        }
        withFormat {
            json { render resultMap as JSON }
            xml { render resultMap as XML }
            '*' { render status: 415, view: "/errors/error415" }
        }
    }

    boolean forwardIfReadOnly() {
        boolean readonly = redisService.doRedisGet("readonly").toBoolean()
        if (readonly) {
            forward(controller: "system", action: "readonly")
            return true
        }
        return false
    }
}
