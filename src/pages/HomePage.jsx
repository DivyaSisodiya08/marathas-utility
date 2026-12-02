import { Alert, Button, Card, Empty, Spin } from 'antd'
import { ReloadOutlined, RightOutlined } from '@ant-design/icons'
import { lazy, Suspense, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { utilityMenuItems } from '../components/AppSidebar'
import { fetchCachedJenkinsRootJobs, getCachedJenkinsRootJobs } from '../services/jenkinsService'

const DeploymentStatusChart = lazy(() => import('../components/DeploymentStatusChart'))

const outcomeColors = {
    Success: '#199b65',
    Failure: '#e14d4d',
    Unstable: '#e7a12d',
    Running: '#3284db',
    Disabled: '#778499',
    Other: '#8663ad',
}

function getJobOutcome(job) {
    const status = String(job.status || '').toLowerCase()
    if (status === 'success') return 'Success'
    if (status === 'failed' || status === 'failure') return 'Failure'
    if (status === 'unstable') return 'Unstable'
    if (status === 'running') return 'Running'
    if (status === 'disabled') return 'Disabled'
    return 'Other'
}

const moduleDescriptions = {
    '/pr-create': 'Prepare a pull request for your repository changes.',
    '/snapshot-upgrade': 'Review and upgrade snapshot dependencies.',
    '/build-status': 'Check the status of image builds.',
    '/spring-boot-upgrade': 'Review Spring Boot upgrade options.',
    '/find-dependency': 'Search for dependencies in your repositories.',
    '/repo-tree': 'Explore repository dependency relationships.',
    '/release-cut': 'Prepare a release cut for a project.',
    '/jenkins-deploy': 'Run and review Jenkins deployments.',
    '/github-access': 'Manage GitHub access for your account.',
}

function HomePage() {
    const modules = utilityMenuItems.filter(({ key }) => key !== '/')
    const [deploymentStatus, setDeploymentStatus] = useState(() => {
        const cachedJobs = getCachedJenkinsRootJobs()
        return { jobs: cachedJobs || [], error: '', loading: cachedJobs === null }
    })
    const [refreshVersion, setRefreshVersion] = useState(0)

    useEffect(() => {
        let isMounted = true

        const loadDeploymentStatus = async () => {
            try {
                const jobs = await fetchCachedJenkinsRootJobs(refreshVersion > 0)
                if (isMounted) {
                    setDeploymentStatus({ jobs, error: '', loading: false })
                }
            } catch (error) {
                if (isMounted) {
                    setDeploymentStatus((current) => ({
                        ...current,
                        error: error.message || 'Failed to load Jenkins deployment status',
                        loading: false,
                    }))
                }
            }
        }

        void loadDeploymentStatus()

        return () => {
            isMounted = false
        }
    }, [refreshVersion])

    const outcomeData = deploymentStatus.jobs.map((job) => ({
        name: job.name || job.jobPath,
        jobPath: job.jobPath,
        status: job.status || 'unknown',
        outcome: getJobOutcome(job),
        count: 1,
    }))
    const outcomeCounts = Object.keys(outcomeColors).map((outcome) => ({
        outcome,
        count: outcomeData.filter((job) => job.outcome === outcome).length,
    }))

    return (
        <main className="home-page">
            <header className="home-intro">
                <div>
                  
                    <p>Repository, build, and release tools</p>
                </div>
                <span className="home-count">{modules.length} modules</span>
            </header>

            <nav className="home-module-grid" aria-label="Utility modules">
                {modules.map(({ key, icon, label }) => (
                    <Link className="home-module-link" key={key} to={key}>
                        <Card className="home-module-card" hoverable>
                            <div className="home-module-heading">
                                <span className="home-module-icon" aria-hidden="true">{icon}</span>
                                <span>{label}</span>
                            </div>
                            <p className="home-module-description">{moduleDescriptions[key]}</p>
                            <span className="home-module-open" aria-hidden="true">
                                <RightOutlined />
                            </span>
                        </Card>
                    </Link>
                ))}
            </nav>

            <Card
                className="home-deploy-chart"
                title="Jenkins job status"
                extra={(
                    <Button
                        icon={<ReloadOutlined />}
                        loading={deploymentStatus.loading}
                        onClick={() => {
                            setDeploymentStatus((current) => ({ ...current, error: '', loading: true }))
                            setRefreshVersion((current) => current + 1)
                        }}
                    >
                        Refresh
                    </Button>
                )}
            >
                {deploymentStatus.error ? <Alert type="warning" showIcon message={deploymentStatus.error} /> : null}
                {!deploymentStatus.loading && !deploymentStatus.error && deploymentStatus.jobs.length === 0 ? (
                    <Empty description="No Jenkins jobs found" />
                ) : null}
                {deploymentStatus.loading && outcomeData.length === 0 ? <Spin tip="Loading Jenkins jobs"><div className="home-deploy-chart-loading" /></Spin> : null}
                {outcomeData.length > 0 ? (
                    <>
                        <div className="home-deploy-status-summary" aria-label={`${outcomeData.length} Jenkins jobs`}>
                            {outcomeCounts.map(({ outcome, count }) => (
                                <span key={outcome}>
                                    <span className="home-deploy-status-dot" style={{ backgroundColor: outcomeColors[outcome] }} />
                                    {outcome} <strong>{count}</strong>
                                </span>
                            ))}
                        </div>
                        <Suspense fallback={<div className="home-deploy-chart-area" />}>
                            <DeploymentStatusChart data={outcomeCounts} colors={outcomeColors} />
                        </Suspense>
                    </>
                ) : null}
            </Card>
        </main>
    )
}

export default HomePage