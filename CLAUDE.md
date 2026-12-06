# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

BioModels is the world's largest repository of mathematical models of biological and biomedical systems (2,700+ published models). Built on the [Jummp](https://bitbucket.org/jummp/jummp/wiki/) infrastructure, it provides versioned model storage, multi-format submission (SBML, COMBINE Archive, PharmML, MDL), collaborative curation, and faceted search powered by Solr.

**Production site:** https://www.biomodels.org

**Tech stack:** Grails 2.5.5 (Groovy/Java), GORM/Hibernate, PostgreSQL/MySQL, Apache Solr 5.4.1, Spring Security, Quartz, Git-backed VCS, Tomcat 7 (production), Docker.

## Institutional Context

BioModels was developed and hosted at EMBL-EBI (European Bioinformatics Institute) for ~20 years with European Commission funding. In 2025, it migrated to the **Laboratory for Systems Medicine (LSM)**, Department of Medicine, Division of Pulmonary, Critical Care & Sleep Medicine, University of Florida. The Earlham Institute (Norwich, UK) and this laboratory now fund and host BioModels.

- LSM BioModels page: https://systemsmedicine.pulmonary.medicine.ufl.edu/biomodels/
- Contact: DOM-LabforSysMedicin@ad.ufl.edu
- EBI migration announcement: https://www.ebi.ac.uk/about/news/updates-from-data-resources/biomodels-moves-university-of-florida/

## Security Enhancement Initiative (2026)

A mandatory security rollout went live **04 May 2026**, announced to all users by email. Features added:

| Feature                         | Detail                                                           |
|---------------------------------|------------------------------------------------------------------|
| Two-Factor Authentication (2FA) | Email-based OTP at login; optional 30-day device trust (JBM-689) |
| Smart Account Lockout           | 1-hour lock after 3 consecutive failed login attempts (JBM-686)  |
| Compromised Password Monitoring | Cross-checks passwords against known breach databases            |
| Updated Password Standards      | Stricter complexity and history rules                            |

**A session waiting for its OTP is anonymous.** After the password check the session already holds the full login, and `session.enabled2FA` stays set until the OTP is verified. `TwoFactorAwareSecurityContextRepository` (the `securityContextRepository` bean in `resources.groovy`) hands such a session an empty context on every request except `/auth/**`, the login POST and the logout, and never saves over the stored login. Do not rely on `VerifyOtpFilters` or the taglib for this: the filter deliberately lets public actions through, and the taglib only hides the header. If a new endpoint has to work with the real user during verification, put it under `/auth/`. Remember-me is switched off (`-rememberMeAuthenticationFilter` on the `/**` chain in `Config.groovy`): its cookie is issued at the password step, so honouring it would bypass the OTP on public pages.

Email templates for this campaign are in `logs/context/` (`email_template.txt`, `email_template.html`). They carry the UF/LSM colours used at the time; do not copy them into new emails, see [HTML template](#html-template).

## Email Conventions

### Subject lines
All transactional emails must follow the pattern:

```
[BioModels] <action description> to <modelId>
```

Examples:
- `[BioModels] Tung Nguyen has added you as a contributor to MODEL2401190005`
- `[BioModels] Tung Nguyen has invited you to contribute to MODEL2401190005 as a Curator`
- `[BioModels] Your contributor access to MODEL2401190005 has been removed`
- `[BioModels] Your 2FA has been Enabled`
- `[BioModels] Your Verification Code`

Rules:
- Always prefix with `[BioModels]` — helps users filter emails and identifies the sender at a glance
- Include the model ID in the subject when the email is about a specific model
- Drop trailing "on BioModels" — the prefix already identifies the product
- Keep subjects concise; put details in the email body

### HTML template
Build HTML emails with `MailingService.wrapHtml(innerBody, [footerNote: ...])`, which renders the shared shell `grails-app/views/templates/email/_shell.gsp`. Pass only the inner body: the shell adds the header, the funding credit and the funders' logos, so do not repeat them in a body. Sender address is `noreply@biomodels.org`. Contact address is `contact@biomodels.org`.

BioModels is funded and hosted by the Earlham Institute and the University of Florida, so emails use neutral colours that belong to neither (JBM-839):

| Element | Colour |
|---|---|
| Top accent bar | `#374151` |
| Header | white background, `#1F2937` text, `#E5E7EB` divider, BioModels logo on the right |
| Primary button (Accept) | `#374151` background, white text |
| Secondary button (Decline) | outline: white background, `#6B7280` border, `#1F2937` text |
| Highlight box (verification code) | `#1F2937` text and left border on `#F3F4F6` |
| Links | `#0F5CB1` |

The header carries the BioModels logo (`BIOMODELS_logo_white.png`, 56 px, copy of `logo_small.png` on white). The footer shows the Earlham logo, then the UF logo, on white. They are small copies with an opaque white background (for dark mode), always loaded from `https://www.biomodels.org/static-assets/images/email/`, whatever `jummp.web.staticAssets.server` says, so that they also show in emails sent by a local server (see `docs/static-assets-settings.md`).

## Commands

```bash
# Development server (port 8080)
./grailsw run-app

# Run all tests
./grailsw test-app

# Run a specific test class
./grailsw test-app net.biomodels.jummp.core.AuthServiceSpec

# Run tests with coverage
./grailsw test-app -coverage && ./grailsw coverage-report

# Build WAR for deployment
./grailsw war

# Clean build artifacts
./grailsw clean

# Run tests for a specific plugin (each plugin has its own `grailsw`)
cd jummp-plugins/jummp-plugin-<name> && ./grailsw test-app <FullyQualifiedTestClassName>
```

Test reports go to `target/test-reports/`. Coverage reports use Cobertura.

End-to-end UI tests (Playwright, public pages only) live in `e2e/` and run against a server that is already up:

```bash
./grailsw run-app                       # in one terminal
cd e2e && npm install && npx playwright install chromium   # first time
npm test                                # desktop and mobile viewports
```

See `e2e/README.md` for the settings (`E2E_BASE_URL`, `E2E_MODEL_ID`, `E2E_BLOCK`) and the limits.

Dependencies are resolved via Maven (configured in `grails-app/conf/BuildConfig.groovy`). If a private Artifactory instance is available, set `JUMMP_ARTIFACTORY_URL` in the environment.

## Architecture

### Plugin-based modular structure

The application is split into a core Grails app (`grails-app/`) and 23+ plugins under `jummp-plugins/`. Each plugin is a self-contained Grails plugin with its own controllers, services, domain classes, and tests.

Key plugins:
- `jummp-plugin-core-api` — shared interfaces, DTOs, and domain adapters used across plugins
- `jummp-plugin-git` — Git-backed versioned file storage for models (via JGit)
- `jummp-plugin-sbml` — SBML format parsing and validation (via JSBML)
- `jummp-plugin-combine-archive` — COMBINE Archive format support
- `jummp-plugin-configuration` — externalised application configuration
- `jummp-plugin-jms` — JMS messaging (background job coordination; disabled by default, only active when `JUMMP_EXPORT=jms`)
- `jummp-plugin-annotation-*` — biological entity annotation
- `jummp-plugin-web-application` — main MVC web layer; also hosts `Team`/contributor management (the former `jummp-plugin-security` plugin was deleted in 2019 and merged in here)

Note: there is no `jummp-plugin-security` or `jummp-plugin-solr` plugin. Spring Security/2FA configuration lives directly in `grails-app/conf/Config.groovy` plus `grails-app/controllers/.../security/AuthController.groovy` and `grails-app/conf/VerifyOtpFilters.groovy`. Solr integration lives in `src/groovy/net/biomodels/jummp/search/` (`SolrBasedSearch`, `SolrServerHolder`), not a separate plugin. See `docs/architecture-analysis.md` for the full plugin inventory and dependency graph (the checked-in `docs/plugin-dependency.dot` is stale and still shows the deleted security plugin).

### Request flow

URL routing is defined in `grails-app/conf/UrlMappings.groovy`. Incoming requests go to controllers in `grails-app/controllers/net/biomodels/jummp/`, which delegate to services in `grails-app/services/net/biomodels/jummp/core/`. Key services:

- `ModelService` — model lifecycle (create, update, publish, delete)
- `SubmissionService` — multistep model submission workflow
- `SearchService` — Solr-backed search and faceting
- `VcsService` — version control operations (delegates to git plugin)
- `FileSystemService` — file storage and retrieval

### Domain model

`grails-app/domain/net/biomodels/jummp/` only contains a handful of local domain classes: `Feedback`, `model.ModelAudit`, `model.ModelHistoryItem`, `security.TwoFactorAuth`. `Team`/`UserTeam` live under `jummp-plugin-web-application`.

The central entities — `Model`, `Revision`, `Publication`, `PublicationLinkProvider`, `RepositoryFile`, `ModelFormat`, `Person`, `User`, `Role`, `UserRole` — are **not present as source in this repository**. They were moved out to a separate Maven project in 2015 (commit `3e92bbf70`) and, for the security-related classes, formerly lived in a `jummp-plugin-security` plugin that was deleted in 2019 (commit `2e9bf35e5`) once its remaining wiring was merged into `jummp-plugin-web-application`. That separate project is **`AnnotationStore`**, whose Maven coordinate is `net.biomodels.jummp:annotationstore` (the `artifactId` is lowercase since JBM-717 — GitHub Packages rejects uppercase — while the Java packages are unchanged). It is declared in `grails-app/conf/BuildConfig.groovy` with its version read from `jummpDependencyVersions.properties` (`annotationStore.version`), which `jummp-plugin-configuration` and `jummp-plugin-core-api` read too — checked out locally as a sibling repo at `../annotationstore` (relative to this repo). Its domain classes live under `src/main/groovy/net/biomodels/jummp/{model,plugins.security}/`. To read or edit these classes' fields/constraints, open that sibling checkout directly; schema changes require cutting a new release there and bumping `annotationStore.version` in `jummpDependencyVersions.properties` (one edit covers the app and both plugins). The indexer (`../biomodels-indexer`) shares the same DB schema and pins its own copy of that version in its `pom.xml`, so bump it there too.

The artifact is published to GitHub Packages (`https://maven.pkg.github.com/ebi-biomodels/repository-archives`), which rejects anonymous reads. To resolve it from the registry, set `JUMMP_ARTIFACTORY_URL` to that URL together with `GITHUB_USERNAME` and `GITHUB_READ_ACCESS_TOKEN` (a PAT with `read:packages`); `BuildConfig.groovy` attaches the token to that repository. A `-SNAPSHOT` already in `~/.m2` also resolves via `mavenLocal()`. Code in this repo consumes them via wrapper/adapter classes in `jummp-plugin-core-api/src/groovy/.../core/adapters/` (`ModelAdapter`, `RevisionAdapter`, `PublicationAdapter`, `PersonAdapter`, etc.), which convert them to `*TransportCommand` DTOs. See `docs/architecture-analysis.md` §3 for full field-level detail on each class.

### Revision deletion (JBM-349)

Deleting a `Revision` (`ModelService.deleteRevision`) is a soft delete at the DB layer but a
**hard, one-way delete at the VCS layer** — this asymmetry is intentional, not a bug:

- **DB**: just flips `revision.deleted = true` and saves; the row stays in `revision` forever
  (audit trail, `revisionNumber` gap preserved, still queryable). There is no
  `undeleteRevision` anywhere (unlike `Model`, which has `undeleteModel`) — nothing ever
  flips the flag back.
- **VCS**: the underlying git commit is actually excised from the branch's reachable
  history via `VcsService`/`GitManager` (`jummp-plugin-git`), not just soft-flagged:
  - Mid-history revision: `GitManager.deleteCommit` cherry-pick-replays every later commit
    onto the deleted one's parent and force-moves the branch; the original commit becomes
    unreachable. If a replayed commit's own diff is empty (e.g. a metadata-only
    resubmission), it forces a real (empty) commit anyway — two revisions can never share
    one commit sha, since `Revision.vcsId` is `unique:'model'`.
  - Latest revision: `VcsService.resetModelRepository` hard-resets the branch pointer to
    the previous revision's commit instead — no replay needed since nothing comes after it.
  - An excised commit isn't instantly gone (it lingers as a loose object until git's next
    GC prunes it), but there is no porcelain path back to it, and later revisions' `vcsId`s
    get remapped away from it — so it is never referenced again.

The model's **first revision (`revisionNumber == 1`) can never be deleted or flagged minor**,
enforced in `ModelService.deleteRevision`/`setMinorRevision` themselves (not just hidden in
the UI) — it must stay retained and unmodifiable as the model's traceable starting point.

The update-model wizard's "amend" checkbox (`SubmissionService`, `isAmend`) has the same
first-revision protection: it must check the revision actually being amended (the current,
non-deleted latest one)'s own `revisionNumber`, never `Model.revisions.size()` — that raw
collection counts deleted revisions too, which previously let the checkbox appear for a
model reduced to just its first revision by an earlier deletion.

### GSP Layouts

Two site-wide layouts live in `grails-app/views/layouts/biomodels/`:

- **`main.gsp`** — the primary layout used by almost every page (login, registration, user management, auth/2FA views, homepage, maintenance). Pages opt in via `<meta name="layout" content="${session['branding.style']}/main"/>` (or hardcoded `biomodels/main`). Contains the 2FA/enrollment amber banner, contextual help panel, and all shared JS/CSS.
- **`newmain.gsp`** — a slimmer layout used only by `jummp-plugin-web-application/.../views/model/display.gsp`. Delegates contextual-help JS to a separate `setup-contextual-help` template; has no 2FA banner. Treat it as legacy — do not add new pages to it.

When adding a new page, use `main.gsp`. When touching the 2FA banner or global JS/CSS, edit `main.gsp` only.

`display.gsp` itself is a debug/staging alternative to `show.gsp` for the model detail page. `ModelController.show` only renders it when the Redis `DEBUGGING_MODE` flag is `true`; in normal production flow it is never reached.

### Configuration

- `grails-app/conf/Config.groovy` — main app config (Spring Security, CORS, logging, mail)
- `grails-app/conf/DataSource.groovy` — database connections (env-aware)
- `grails-app/conf/BuildConfig.groovy` — dependencies and build settings
- `grails-app/conf/BootStrap.groovy` — startup initialisation

### Testing

Tests use the Spock framework (`.groovy` files in `test/unit/` and `test/integration/`). Unit tests use Grails unit testing mixins; integration tests require a running Spring context. Test fixtures are in `test/files/`.

### Commit style

Commits follow the pattern `JBM-### type: message` where the type is `fix`, `feat`, `chore`, or `docs`, e.g. `JBM-686 fix: skip attempt counting for non-existing users`.
