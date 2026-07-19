import { useState, useEffect } from 'react';
import {
  Card,
  Col,
  Row,
  Statistic,
  Table,
  Tag,
  Progress,
  Spin,
  Typography,
  Space,
  Badge,
} from 'antd';
import {
  ArrowUpOutlined,
  FireOutlined,
  ShoppingCartOutlined,
  TeamOutlined,
  BarChartOutlined,
} from '@ant-design/icons';
import type { DashboardData } from '../../types';
import { getDashboard } from '../../api';
import dayjs from 'dayjs';

const { Text } = Typography;

export default function Dashboard() {
  const [data, setData] = useState<DashboardData | null>(null);
  const [loading, setLoading] = useState(true);

  const fetchData = async () => {
    try {
      const result = await getDashboard();
      setData(result);
    } catch (e) {
      console.error('Failed to fetch dashboard', e);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchData();
    const interval = setInterval(fetchData, 5000);
    return () => clearInterval(interval);
  }, []);

  if (loading && !data) {
    return (
      <div style={{ textAlign: 'center', padding: 100 }}>
        <Spin size="large" />
      </div>
    );
  }

  if (!data) return null;

  const systemStatusColor = (connected: boolean) =>
    connected ? 'success' : 'error';

  return (
    <div>
      {/* Top Stats Cards */}
      <Row gutter={[16, 16]}>
        <Col xs={24} sm={12} md={6}>
          <Card hoverable>
            <Statistic
              title="总事件数"
              value={data.totalEvents}
              prefix={<BarChartOutlined style={{ color: '#1677ff' }} />}
              valueStyle={{ color: '#1677ff' }}
            />
            <Text type="secondary" style={{ fontSize: 12 }}>
              <ArrowUpOutlined /> 启动后记录，{data.eventsPerMinute} events/min
            </Text>
          </Card>
        </Col>
        <Col xs={24} sm={12} md={6}>
          <Card hoverable>
            <Statistic
              title="活跃用户"
              value={data.totalUsers}
              prefix={<TeamOutlined style={{ color: '#52c41a' }} />}
              valueStyle={{ color: '#52c41a' }}
            />
            <Text type="secondary" style={{ fontSize: 12 }}>
              本进程已记录用户
            </Text>
          </Card>
        </Col>
        <Col xs={24} sm={12} md={6}>
          <Card hoverable>
            <Statistic
              title="商品总数"
              value={data.totalProducts}
              prefix={<ShoppingCartOutlined style={{ color: '#722ed1' }} />}
              valueStyle={{ color: '#722ed1' }}
            />
            <Text type="secondary" style={{ fontSize: 12 }}>
              6 个类目
            </Text>
          </Card>
        </Col>
        <Col xs={24} sm={12} md={6}>
          <Card hoverable>
            <Statistic
              title="平均转化率"
              value={data.avgConversionRate * 100}
              precision={2}
              suffix="%"
              prefix={<FireOutlined style={{ color: '#fa541c' }} />}
              valueStyle={{ color: '#fa541c' }}
            />
            <Text type="secondary" style={{ fontSize: 12 }}>
              购买/总行为
            </Text>
          </Card>
        </Col>
      </Row>

      {/* Event Trend Chart */}
      <Card
        title="真实事件趋势（最近 30 分钟）"
        style={{ marginTop: 16 }}
        extra={<Badge status="processing" text="实时更新" />}
      >
        <div style={{ display: 'flex', alignItems: 'flex-end', height: 200, gap: 2 }}>
          {data.eventTrend.map((point, idx) => {
            const maxCount = Math.max(1, ...data.eventTrend.map(p => p.count));
            const heightPct = (point.count / maxCount) * 100;
            return (
              <div
                key={idx}
                style={{
                  flex: 1,
                  display: 'flex',
                  flexDirection: 'column',
                  alignItems: 'center',
                  justifyContent: 'flex-end',
                  height: '100%',
                }}
              >
                <div
                  style={{
                    width: '100%',
                    height: `${heightPct}%`,
                    background: 'linear-gradient(180deg, #4096ff 0%, #1677ff 100%)',
                    borderRadius: '4px 4px 0 0',
                    minHeight: 4,
                    transition: 'height 0.5s ease',
                  }}
                  title={`${point.count} events`}
                />
                {idx % 5 === 0 && (
                  <Text
                    type="secondary"
                    style={{ fontSize: 10, marginTop: 4, transform: 'rotate(-45deg)' }}
                  >
                    {dayjs(point.timestamp).format('HH:mm')}
                  </Text>
                )}
              </div>
            );
          })}
        </div>
      </Card>

      {/* Hot Products & Action Distribution */}
      <Row gutter={[16, 16]} style={{ marginTop: 16 }}>
        <Col xs={24} lg={14}>
          <Card title="目录热度榜（含演示基线）" extra={<FireOutlined style={{ color: '#fa541c' }} />}>
            <Table
              dataSource={data.hotProducts}
              rowKey="productId"
              size="small"
              pagination={false}
              columns={[
                {
                  title: '#',
                  width: 50,
                  render: (_, __, idx) => (
                    <Tag color={idx < 3 ? 'volcano' : 'default'} style={{ borderRadius: '50%', width: 24, textAlign: 'center' }}>
                      {idx + 1}
                    </Tag>
                  ),
                },
                { title: '商品', dataIndex: 'productName', key: 'name' },
                {
                  title: '热度',
                  dataIndex: 'score',
                  key: 'score',
                  width: 100,
                  render: (val: number) => (
                    <Progress
                      percent={Math.min(100, (val / data.hotProducts[0].score) * 100)}
                      size="small"
                      format={() => val.toFixed(0)}
                    />
                  ),
                },
                {
                  title: '点击',
                  dataIndex: 'clickCount',
                  key: 'click',
                  width: 70,
                  render: (v: number) => v.toLocaleString(),
                },
                {
                  title: '收藏',
                  dataIndex: 'collectCount',
                  key: 'collect',
                  width: 70,
                  render: (v: number) => v.toLocaleString(),
                },
                {
                  title: '购买',
                  dataIndex: 'purchaseCount',
                  key: 'purchase',
                  width: 70,
                  render: (v: number) => <Text strong style={{ color: '#fa541c' }}>{v.toLocaleString()}</Text>,
                },
              ]}
            />
          </Card>
        </Col>
        <Col xs={24} lg={10}>
          <Card title="行为分布">
            <div style={{ display: 'flex', flexDirection: 'column', gap: 16 }}>
              {data.actionDistribution.map((item) => {
                const colors: Record<string, string> = {
                  browse: '#1677ff',
                  click: '#52c41a',
                  collect: '#faad14',
                  purchase: '#fa541c',
                  recommend_click: '#13c2c2',
                  dislike: '#8c8c8c',
                };
                return (
                  <div key={item.action}>
                    <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 4 }}>
                      <Space>
                        <div
                          style={{
                            width: 12,
                            height: 12,
                            borderRadius: 3,
                            background: colors[item.action],
                          }}
                        />
                        <Text>{item.label}</Text>
                      </Space>
                      <Text strong>
                        {item.count.toLocaleString()}{' '}
                        <Text type="secondary" style={{ fontSize: 12 }}>
                          ({(item.percentage * 100).toFixed(1)}%)
                        </Text>
                      </Text>
                    </div>
                    <Progress
                      percent={item.percentage * 100}
                      strokeColor={colors[item.action]}
                      showInfo={false}
                    />
                  </div>
                );
              })}
            </div>
          </Card>
        </Col>
      </Row>

      {/* Category Stats & System Status */}
      <Row gutter={[16, 16]} style={{ marginTop: 16 }}>
        <Col xs={24} lg={14}>
          <Card title="类目统计">
            <Table
              dataSource={data.categoryStats}
              rowKey="categoryId"
              size="small"
              pagination={false}
              columns={[
                { title: '类目', dataIndex: 'categoryName', key: 'name' },
                {
                  title: '事件数',
                  dataIndex: 'eventCount',
                  key: 'events',
                  render: (v: number) => v.toLocaleString(),
                },
                {
                  title: '独立用户',
                  dataIndex: 'uniqueUsers',
                  key: 'users',
                  render: (v: number) => v.toLocaleString(),
                },
                {
                  title: '转化率',
                  dataIndex: 'conversionRate',
                  key: 'conv',
                  render: (v: number) => (
                    <Tag color={v > 0.08 ? 'green' : v > 0.05 ? 'gold' : 'red'}>
                      {(v * 100).toFixed(2)}%
                    </Tag>
                  ),
                },
              ]}
            />
          </Card>
        </Col>
        <Col xs={24} lg={10}>
          <Card title="系统状态">
            <Space direction="vertical" style={{ width: '100%' }} size="middle">
              {[
                { name: 'Redis', status: data.systemStatus.redisConnected, desc: '热度缓存 & 推荐结果' },
                { name: 'HBase', status: data.systemStatus.hbaseConnected, desc: '用户画像 & 浏览历史' },
                { name: 'Elasticsearch', status: data.systemStatus.esConnected, desc: '商品搜索 & 日志分析' },
                { name: 'Kafka', status: data.systemStatus.kafkaConnected, desc: '事件流消息队列' },
              ].map((s) => (
                <div
                  key={s.name}
                  style={{
                    display: 'flex',
                    justifyContent: 'space-between',
                    alignItems: 'center',
                    padding: '12px 16px',
                    background: '#fafafa',
                    borderRadius: 8,
                    border: '1px solid #f0f0f0',
                  }}
                >
                  <div>
                    <Text strong>{s.name}</Text>
                    <br />
                    <Text type="secondary" style={{ fontSize: 12 }}>{s.desc}</Text>
                  </div>
                  <Badge status={systemStatusColor(s.status)} text={s.status ? '正常' : '异常'} />
                </div>
              ))}
              <div style={{ textAlign: 'center', marginTop: 8 }}>
                <Text type="secondary" style={{ fontSize: 12 }}>
                  Version {data.systemStatus.version}
                </Text>
              </div>
            </Space>
          </Card>
        </Col>
      </Row>
    </div>
  );
}
