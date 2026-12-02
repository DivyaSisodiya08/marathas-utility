async function parseJsonSafe(response) {
    return response.json().catch(() => ({}))
}

const JENKINS_ROOT_JOBS_CACHE_KEY = 'jenkins_root_jobs_v1'
let cachedRootJobs = null
let rootJobsRequest = null
let rootJobsRequestVersion = 0

export function getCachedJenkinsRootJobs() {
    if (cachedRootJobs !== null) {
        return cachedRootJobs
    }

    try {
        const stored = sessionStorage.getItem(JENKINS_ROOT_JOBS_CACHE_KEY)
        if (stored !== null) {
            const jobs = JSON.parse(stored)
            if (Array.isArray(jobs)) {
                cachedRootJobs = jobs
                return jobs
            }
        }
    } catch {
        return null
    }

    return null
}

export function fetchCachedJenkinsRootJobs(force = false) {
    const cached = getCachedJenkinsRootJobs()
    if (!force && cached !== null) {
        return Promise.resolve(cached)
    }
    if (!force && rootJobsRequest) {
        return rootJobsRequest
    }

    const requestVersion = ++rootJobsRequestVersion
    const request = fetchJenkinsJobs('', true, true).then((jobs) => {
        if (requestVersion === rootJobsRequestVersion) {
            cachedRootJobs = jobs
            try {
                sessionStorage.setItem(JENKINS_ROOT_JOBS_CACHE_KEY, JSON.stringify(jobs))
            } catch {
                return jobs
            }
        }
        return jobs
    }).finally(() => {
        if (rootJobsRequest === request) {
            rootJobsRequest = null
        }
    })

    rootJobsRequest = request
    return request
}

export async function fetchJenkinsConfig() {
    const response = await fetch('/api/jenkins/config', {
        credentials: 'include',
    })

    const payload = await parseJsonSafe(response)

    if (!response.ok) {
        throw new Error(payload?.message || 'Failed to fetch Jenkins config')
    }

    return payload
}

export async function fetchJenkinsJobs(jobPath = '', recursive = false, root = false) {
    const query = new URLSearchParams()
    if (jobPath && jobPath.trim()) {
        query.set('jobPath', jobPath.trim())
    }
    query.set('recursive', String(recursive))
    if (root) {
        query.set('root', 'true')
    }

    const response = await fetch(`/api/jenkins/jobs?${query.toString()}`, {
        credentials: 'include',
    })

    const payload = await parseJsonSafe(response)

    if (!response.ok || !Array.isArray(payload)) {
        const message = Array.isArray(payload)
            ? 'Failed to fetch Jenkins jobs'
            : payload?.message || 'Failed to fetch Jenkins jobs'
        throw new Error(message)
    }

    return payload
}

export async function fetchJenkinsBuilds(jobPath = '', limit = 20) {
    const query = new URLSearchParams()
    if (jobPath && jobPath.trim()) {
        query.set('jobPath', jobPath.trim())
    }
    query.set('limit', String(limit || 20))

    const response = await fetch(`/api/jenkins/builds?${query.toString()}`, {
        credentials: 'include',
    })

    const payload = await parseJsonSafe(response)

    if (!response.ok || !Array.isArray(payload)) {
        const message = Array.isArray(payload)
            ? 'Failed to fetch Jenkins builds'
            : payload?.message || 'Failed to fetch Jenkins builds'
        throw new Error(message)
    }

    return payload
}

export async function triggerJenkinsDeploy(request) {
    const response = await fetch('/api/jenkins/deploy', {
        method: 'POST',
        credentials: 'include',
        headers: {
            'Content-Type': 'application/json',
        },
        body: JSON.stringify(request || {}),
    })

    const payload = await parseJsonSafe(response)

    if (!response.ok) {
        throw new Error(payload?.message || 'Failed to trigger Jenkins deploy')
    }

    return payload
}
