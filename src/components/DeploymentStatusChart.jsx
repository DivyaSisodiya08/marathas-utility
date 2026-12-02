import { Bar, BarChart, CartesianGrid, Cell, LabelList, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'

function DeploymentStatusChart({ data, colors }) {
    const total = data.reduce((sum, item) => sum + item.count, 0)

    return (
        <div
            className="home-deploy-chart-area"
            style={{ height: 280 }}
            role="img"
            aria-label={`Jenkins job status counts for ${total} jobs`}
        >
            <ResponsiveContainer width="100%" height="100%">
                <BarChart data={data} layout="vertical" margin={{ top: 8, right: 42, bottom: 8, left: 0 }}>
                    <CartesianGrid stroke="#e7ebef" horizontal={false} />
                    <XAxis type="number" allowDecimals={false} tickLine={false} axisLine={false} />
                    <YAxis type="category" dataKey="outcome" width={72} interval={0} tickLine={false} axisLine={false} />
                    <Tooltip formatter={(value) => [value, 'Jobs']} />
                    <Bar dataKey="count" barSize={24} radius={[0, 4, 4, 0]}>
                        {data.map((item) => (
                            <Cell key={item.outcome} fill={colors[item.outcome]} />
                        ))}
                        <LabelList dataKey="count" position="right" fill="#435163" fontSize={12} />
                    </Bar>
                </BarChart>
            </ResponsiveContainer>
        </div>
    )
}

export default DeploymentStatusChart