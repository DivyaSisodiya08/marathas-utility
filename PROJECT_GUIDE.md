# Marathas Utility: Workflow and User Guide

This guide describes how to run the application and use its repository, build, release, and deployment tools. It is based on the current frontend and backend implementation.

## What the application does

Marathas Utility is a browser-based dashboard for working with GitHub repositories and Jenkins jobs. The React frontend calls a Spring Boot API; the backend uses configured credentials to communicate with GitHub and Jenkins.

The application can read repository metadata and `pom.xml` files, inspect and dispatch GitHub Actions, prepare branch and pull-request changes, and query or trigger Jenkins jobs. Some actions write changes to remote repositories or start builds, so review previews and target selections before confirming them.

## Technical design and architecture

### System overview

The application is a two-part web system: a React single-page application handles navigation and interaction, while a Spring Boot service provides the same-origin-style `/api` boundary and integrates with GitHub, Jenkins, and the configured external authentication service.

```mermaid
flowchart LR
    U[User / browser] --> FE[React SPA<br/>Vite development server]
    FE --> FS[Frontend service modules<br/>authService / githubService / jenkinsService]
    FS -->|/api requests with session cookies| VP[Vite /api proxy]
    VP --> AF[Spring Boot AuthFilter]
    AF --> AC[REST controllers<br/>Auth / GitHub / Jenkins]
    AC --> S[Integration services]
    S --> GH[GitHub REST API<br/>repositories, branches, PRs, Actions]
    S --> JE[Jenkins API<br/>jobs, builds, deploy queue]
    S --> EX[External authentication API<br/>optional]
    AF <--> HS[HTTP session<br/>authenticated user, PAT, repo cache]
    FE <--> BS[Browser state and storage<br/>memory, sessionStorage, localStorage]
```

In local development the browser reaches Vite (normally port `5173`); Vite forwards `/api` calls to Spring Boot on port `8080`. The backend also has CORS configuration for the local frontend ports `5173` and `5174`, with credentialed requests enabled.

### Frontend structure

- `src/main.jsx` mounts the React application and shared Ant Design styles.
- `src/App.jsx` owns the current in-memory signed-in state and switches between the login view and the authenticated router.
- `src/router/AppRouter.jsx` maps URL paths to page components, with `DashboardLayout` providing the sidebar, page title, and logout action.
- `src/pages/` contains the user workflows. `FindDependencyPage` reuses `SpringBootUpgradePage` in dependency-only mode.
- `src/components/` and `src/layout/` contain shared UI such as navigation and the deployment chart.
- `src/services/` contains browser-side API clients. These normalize responses, include session credentials, and expose operations to page components.

The pages coordinate form state, loading indicators, confirmations, and result messages. They call the service modules rather than contacting GitHub or Jenkins directly. The signed-in flag currently exists only in React memory, so reloading the page returns to the login screen even if the backend session cookie still exists. Workflow plans such as snapshot and Spring Boot upgrades are kept in browser session storage; repository-tree definitions use local storage. Repository lists are cached in browser memory and storage to support reuse across pages.

### Backend structure

- `MarathasUtilityBackendApplication` is the Spring Boot entry point and enables typed configuration properties.
- `filter/AuthFilter` protects API requests with an authenticated HTTP session, except public login/logout and health paths.
- `controller/` exposes JSON endpoints grouped by authentication, GitHub, and Jenkins.
- `service/` contains authentication and integration logic, including GitHub repository/PAT operations, build status, pull requests, snapshot upgrades, and Jenkins operations.
- `model/` holds request/response data types; `config/` binds environment-backed settings and configures web behavior.
- `src/main/resources/application.yml` defines server defaults and environment-variable bindings.

The backend uses servlet HTTP sessions (configured for 30 minutes), not a client-side token scheme. The GitHub PAT is validated and held in the session; `AuthFilter` makes the current request's PAT available through `GithubPatContext` and clears that thread-local context after the request. Jenkins credentials and service URLs are supplied through typed configuration. No application database is configured in the current runtime configuration; session and browser storage are used for session data and client-side UI state.

### API and integration boundary

The frontend talks only to the backend API:

| API group | Main responsibilities |
| --- | --- |
| `/api/auth` | Sign in and sign out |
| `/api/github` | PAT status and management, repositories, POM/dependency data, branches, pull requests, upgrades, release cuts, and GitHub Actions |
| `/api/jenkins` | Jenkins config, job discovery, build history, and deployment triggering |

Controllers translate HTTP requests into service operations and JSON responses. Integration services communicate with GitHub/Jenkins or the external authentication service using backend-held configuration and request/session credentials; third-party credentials are not meant to be embedded in the frontend bundle.

### Runtime and implementation baseline

- Frontend: React 19, React Router, Ant Design, and Vite.
- Backend: Java 17, Spring Boot 3.3.x, Spring Web, and Maven.
- The frontend development proxy targets `http://localhost:8080`; backend API port is configurable through Spring server configuration.
- Useful verification commands are `npm run lint`, `npm run build`, and `mvn test` from the backend directory.

## Requirements

- Node.js and npm for the frontend.
- Java 17 and Maven for the backend.
- Network access to GitHub and to the configured Jenkins/authentication services.
- A GitHub Personal Access Token (PAT) for repository tools.
- Jenkins credentials if using Jenkins features.

## Start the application locally

Open two terminals from the project root.

1. Start the backend from `backend`:

   ```sh
   cd backend
   mvn spring-boot:run
   ```

   The backend listens on `http://localhost:8080`.

2. Start the frontend from the project root:

   ```sh
   npm install
   npm run dev
   ```

   Open the Vite URL printed in the terminal (typically `http://localhost:5173`). Requests to `/api` are proxied to the backend on port `8080`.

In VS Code, the `Backend (Spring Boot)` launch configuration can load environment variables from `.vscode/backend.env`. That file is ignored by Git; keep tokens and passwords out of source control, documentation, screenshots, and chat.

## Configure access

### Application sign-in

The login screen asks for a user ID and password. The backend defaults to `AUTH_MODE=dummy`, where any non-empty credentials are accepted; this is suitable only for local development and is not production authentication. In `external` mode, the backend submits credentials to the configured external authentication URL and expects a token in the response.

Set the authentication mode and external endpoint through environment variables:

| Variable | Purpose | Default |
| --- | --- | --- |
| `AUTH_MODE` | Authentication mode (`dummy` or `external`) | `dummy` |
| `AUTH_EXTERNAL_URL` | External login URL used in `external` mode | `https://dev.r53.stratas.net/cm/login` |
| `AUTH_EXTERNAL_SUBMIT_VALUE` | Submit field value sent to the external login service | `Login` |

The backend uses an HTTP session (30-minute configured timeout), and API requests require an authenticated session. Logging out ends the frontend's authenticated view and calls the backend logout endpoint.

### GitHub access

After signing in, open **GitHub Access**:

1. Create a fine-grained PAT in GitHub.
2. Grant access only to the repositories and permissions needed for your tasks. Repository contents, pull requests, and GitHub Actions are used by the available features; the exact permissions required depend on the operation.
3. Paste the token into the masked input and choose **Save PAT to Session**.
4. Choose **Fetch Repo** to load repositories. The page shows repository names and links.
5. Choose **Clear PAT from Session** when you no longer need the token.

The backend validates and associates the PAT with the current session. Do not put a real token in source code or commit it. An optional backend-wide `GITHUB_PERSONAL_TOKEN` can also be supplied through the environment for development or server configuration.

### Jenkins access

Configure Jenkins on the backend using:

| Variable | Purpose | Default |
| --- | --- | --- |
| `JENKINS_BASE_URL` | Jenkins server URL | `http://devops-jenkins.r53.stratas.net:8080` |
| `JENKINS_USERNAME` | Jenkins account name | `jenkins` |
| `JENKINS_API_TOKEN` | Jenkins API token | `jenkins` |
| `JENKINS_DEFAULT_JOB_PATH` | Initial job path shown in deployment tools | `deploy/non-prod/us-east-1/stratas-nonprod/dev` |

The default username/token values are configuration fallbacks, not credentials to rely on. Supply valid credentials through environment variables for a real Jenkins server.

## Dashboard and feature workflows

Use the sidebar to switch between the main tools. The Home page also links to the listed modules and shows a summary of Jenkins job outcomes.

### Home

- Shows cards linking to utility modules.
- Loads Jenkins root-job status and summarizes jobs as success, failure, unstable, running, disabled, or other.
- Use **Refresh** to request updated status.

### GitHub Access

Use this page first when other GitHub tools do not yet have a repository list. Save a PAT, fetch repositories, and clear the token when finished. Repository lists are cached in the browser to reduce repeat requests; fetching again refreshes the list.

### Create Pull Request

1. Select a repository and wait for its branches to load.
2. Select the base branch.
3. Choose an existing compare branch, or choose **New Branch** and enter a branch name. A new branch is created from the selected base branch before the PR request.
4. Enter a title and optional description, then choose **Create PR**.
5. Review the result and use **Open Pull Request** to inspect it on GitHub.

If GitHub finds an existing matching PR, the page reports that it was reused rather than creating a duplicate.

### Snapshot Upgrade

Use this to update snapshot versions in Maven POM files and Docker workflow `VERSION_TAG` values.

1. Select a repository and branch.
2. Read the POM to identify its current version.
3. Enter the target snapshot version and optionally a Jira ticket.
4. Generate the preview. Select the preview lines to apply and review the proposed changes.
5. Confirm the preview, choose whether to use a new or existing branch, and optionally request a PR.
6. Run the upgrade and review the result or PR link.

The update is applied to GitHub only after the preview is confirmed and the upgrade is run.

### Build Status

1. Fetch repositories (or use the previously loaded repository list).
2. Select a repository and, optionally, a branch. Leaving the branch empty includes runs from all branches.
3. Choose a workflow category or **All Builds**, then select **Check Build Status**.
4. To start a workflow, select a specific branch and workflow category, then choose **Run Build**. **All Builds** is a filter, not a workflow to dispatch.
5. Review the workflow table, status, run link, and updated time. The page checks again briefly after dispatching to show a new run if it appears.

### Spring Boot Upgrade

1. Select a repository and branch, read its POM, and enter the target Spring Boot version.
2. Generate and review the Spring Boot changes preview.
3. Confirm the preview, choose or create a branch, and select **Create/Update Branch**.
4. Once the branch is prepared, choose **Create PR** and review the returned PR details.

The page also has repository/dependency discovery controls and a build-status section. **Find dependency** opens the dependency-discovery view of the same page; it focuses on selecting repositories and branches, discovering a POM dependency graph, and inspecting the resulting tree. The full Spring Boot Upgrade page also includes shared-version and known-group/repository-finder controls.

### Find dependency

Use the dependency discovery view to choose repositories for analysis, set a default branch (default `master`), and select **Discover Graph**. Inspect the generated dependency tree; use repository search and group controls to find and select repositories for analysis.

### Release Cut

This workflow creates or updates a permanent `release/<version>` branch and a version-cut branch, removes `-SNAPSHOT` from relevant POM/dependency versions, updates the Docker workflow version and its `push` and `pull_request` branch filters from `master` to the release branch, and opens a PR against the release branch.

1. Select a repository and its source/feature branch.
2. Enter the release version, optional Jira ticket, and release-cut branch details.
3. Select **Preview Release Changes** and review the POM, Docker version, and branch-filter findings. Both POM and Docker workflow findings read from `master`, the base of the cut branch. The selected source branch determines the release version; properties that exist only on that selected branch are not included in the cut.
4. Check the confirmation box only after reviewing the preview, then select **Run Release Cut**.
5. Review the result and PR link.

This workflow uses the entered cut-branch name and adds a unique suffix if that branch already exists. The result shows the branch actually created. It writes branches and changes to GitHub; verify the repository and branch before running it.

SNAPSHOT property values are previewed and removed from every POM properties block, including profiles. Invalid POM XML stops preview generation rather than returning an incomplete list of changes.

### Jenkins Deploy

1. Enter a Jenkins job path or paste a full Jenkins job URL.
2. Select **Load Jobs** and choose a job from the list.
3. Choose **Check Status** to load recent builds, or **Trigger Deploy** to queue the selected job.
4. Review the build table; filter by build number or status, or follow **View Build** to open Jenkins.

The page initially uses the configured default job path. A deployment request queues a Jenkins job; it does not wait for the deployment to finish.

### Repository Tree

The repository-tree route (`/repo-tree`) lets you create named relation trees, connect parent and child repositories, nest child nodes under any selected parent, and delete nodes or whole trees. Tree definitions are saved in the current browser's local storage, not sent to GitHub. The route exists but is not currently listed in the sidebar; open `/repo-tree` directly while signed in.

## Data, state, and practical tips

- GitHub repositories are shared across pages and cached by the frontend. Use a refresh/fetch action if repository lists appear stale.
- Repository-tree definitions persist in browser local storage. Spring Boot and snapshot workflow plans use session storage and may not survive closing the browser session.
- API calls use the signed-in browser session; keep the browser session private, especially when using GitHub or Jenkins access.
- Preview-based workflows should be treated as change operations: inspect the selected repository, source branch, version, and preview before confirming.
- Errors from API calls appear in page notifications. If a request fails, confirm that both services are running, access is configured, and the selected repository/job is available to the configured account.

## Developer checks

From the project root:

```sh
npm run lint
npm run build
```

From `backend`:

```sh
mvn test
```

## Main implementation areas

- `src/pages/` — dashboard and workflow screens.
- `src/components/` and `src/layout/` — shared navigation, layout, and status visualization.
- `src/services/` — frontend API clients.
- `backend/src/main/java/` — Spring Boot controllers, services, session authentication, and integration logic.
- `backend/src/main/resources/application.yml` — backend defaults and environment-variable bindings.
