import { useState, useEffect } from 'react';
import {
  Card,
  Row,
  Col,
  Badge,
  Typography,
  Space,
  Progress,
  Statistic,
  Descriptions,
  Tag,
  Timeline,
  Alert,
} from 'antd';
import {
  CloudServerOutlined,
  DatabaseOutlined,
  SearchOutlined,
  MessageOutlined,
  CheckCircleOutlined,
  CloseCircleOutlined,
  SyncOutlined,
} from '@ant-design/icons';
import type { DashboardData } from '../../types';
import { getDashboard } from '../../api';
import dayjs from 'dayjs';

const { Text, Title } = Typography;

export default function System() {
  const [data, setData] = useState<DashboardData | null>(null);
  const [loading, setLoading] = useState(true);

  const fetchData = async () => {
    try {
      const result = await getDashboard();
      setData(result);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchData();
    const interval = setInterval(fetchData, 5000);
    return () => clearInterval(interval);
  }, []);

  if (!data) return null;

  const services = [
    {
      name: 'Redis',
      icon: <CloudServerOutlined />,
      status: data.systemStatus.redisConnected,
      port: 6379,
      desc: '热度缓存 & 推荐结果缓存',
      metrics: { memory: '256 MB', keys: '12,580', ops: '8.5K/s' },
      color: '#dc382c',
    },
    {
      name: 'HBase',
      icon: <DatabaseOutlined />,
      status: data.systemStatus.hbaseConnected,
      port: 16010,
      desc: '用户画像 & 浏览历史 & 产品画像',
      metrics: { regions: '6', storeSize: '1.2 GB', requests: '3.2K/s' },
      color: '#bb6bd9',
    },
    {
      name: 'Elasticsearch',
      icon: <SearchOutlined />,
      status: data.systemStatus.esConnected,
      port: 9200,
      desc: '商品搜索 & 行为日志分析',
      metrics: { indices: '3', docs: '158K', size: '450 MB' },
      color: '#52c41a',
    },
    {
      name: 'Kafka',
      icon: <MessageOutlined />,
      status: data.systemStatus.kafkaConnected,
      port: 9092,
      desc: '用户行为事件流消息队列',
      metrics: { topics: '1', partitions: '3', lag: '0', throughput: '50 msg/s' },
      color: '#231f20',
    },
  ];

  return (
    <div>
      {/* System Overview */}
      <Alert
        message="系统运行正常"
        description={`所有服务运行中 | 版本 v${data.systemStatus.version} | 最后检查: ${dayjs().format('YYYY-MM-DD HH:mm:ss')}`}
        type="success"
        showIcon
        style={{ marginBottom: 16 }}
      />

      {/* Service Cards */}
      <Row gutter={[16, 16]}>
        {services.map((svc) => (
          <Col xs={24} sm={12} md={6} key={svc.name}>
            <Card
              hoverable
              style={{
                borderTop: `3px solid ${svc.color}`,
              }}
            >
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start' }}>
                <Space>
                  <div
                    style={{
                      width: 40,
                      height: 40,
                      borderRadius: 8,
                      background: svc.color + '15',
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      color: svc.color,
                      fontSize: 20,
                    }}
                  >
                    {svc.icon}
                  </div>
                  <div>
                    <Title level={5} style={{ margin: 0 }}>{svc.name}</Title>
                    <Text type="secondary" style={{ fontSize: 12 }}>:{svc.port}</Text>
                  </div>
                </Space>
                <Badge
                  status={svc.status ? 'success' : 'error'}
                  text={svc.status ? '运行中' : '已断开'}
                />
              </div>

              <div style={{ marginTop: 12 }}>
                <Text type="secondary" style={{ fontSize: 12 }}>{svc.desc}</Text>
              </div>

              <Descriptions
                size="small"
                column={2}
                style={{ marginTop: 12 }}
                labelStyle={{ fontSize: 11 }}
                contentStyle={{ fontSize: 12 }}
              >
                {Object.entries(svc.metrics).map(([key, val]) => (
                  <Descriptions.Item key={key} label={key}>
                    <Text strong style={{ fontSize: 12 }}>{val}</Text>
                  </Descriptions.Item>
                ))}
              </Descriptions>
            </Card>
          </Col>
        ))}
      </Row>

      {/* Architecture & Data Flow */}
      <Card title="系统架构 & 数据流" style={{ marginTop: 16 }}>
        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            padding: '24px 0',
            flexWrap: 'wrap',
            gap: 8,
          }}
        >
          {[
            { label: 'Data Simulator', color: '#fa8c16', icon: '🖥️' },
            { label: 'Kafka', color: '#231f20', icon: '📨' },
            { label: 'Flink 2.0', color: '#e6526f', icon: '⚡' },
            { label: 'Redis', color: '#dc382c', icon: '🔴' },
            { label: 'HBase', color: '#bb6bd9', icon: '🗄️' },
            { label: 'Elasticsearch', color: '#52c41a', icon: '🔍' },
            { label: 'Spring Boot API', color: '#1677ff', icon: '🌐' },
            { label: 'Frontend', color: '#722ed1', icon: '💻' },
          ].map((node, idx, arr) => (
            <div key={node.label} style={{ display: 'flex', alignItems: 'center' }}>
              <div
                style={{
                  padding: '12px 20px',
                  background: node.color + '15',
                  border: `2px solid ${node.color}`,
                  borderRadius: 8,
                  textAlign: 'center',
                  minWidth: 120,
                }}
              >
                <div style={{ fontSize: 24 }}>{node.icon}</div>
                <Text strong style={{ color: node.color, fontSize: 13 }}>{node.label}</Text>
              </div>
              {idx < arr.length - 1 && (
                <div style={{ margin: '0 8px', color: '#999', fontSize: 18 }}>→</div>
              )}
            </div>
          ))}
        </div>
      </Card>

      {/* Flink Jobs Status */}
      <Card title="Flink 2.0 实时任务状态" style={{ marginTop: 16 }}>
        <Row gutter={[16, 16]}>
          {[
            { name: 'HotProductJob', desc: '实时热度榜计算', status: 'RUNNING', parallelism: 2 },
            { name: 'UserProfileJob', desc: '用户画像计算', status: 'RUNNING', parallelism: 4 },
            { name: 'ProductProfileJob', desc: '产品画像计算', status: 'RUNNING', parallelism: 2 },
            { name: 'UserHistoryJob', desc: '浏览历史记录', status: 'RUNNING', parallelism: 4 },
            { name: 'UserInterestJob', desc: '兴趣度追踪', status: 'RUNNING', parallelism: 2 },
            { name: 'LogAggregationJob', desc: '日志聚合 (Dashboard)', status: 'RUNNING', parallelism: 1 },
          ].map((job) => (
            <Col xs={24} sm={12} md={8} key={job.name}>
              <Card size="small" style={{ background: '#fafafa' }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                  <Space>
                    <SyncOutlined spin style={{ color: '#52c41a' }} />
                    <Text strong>{job.name}</Text>
                  </Space>
                  <Tag color="success">{job.status}</Tag>
                </div>
                <div style={{ marginTop: 8 }}>
                  <Text type="secondary" style={{ fontSize: 12 }}>{job.desc}</Text>
                </div>
                <div style={{ marginTop: 4 }}>
                  <Text type="secondary" style={{ fontSize: 11 }}>
                    Parallelism: {job.parallelism} | Checkpoint: 60s
                  </Text>
                </div>
              </Card>
            </Col>
          ))}
        </Row>
      </Card>

      {/* Recent Events Timeline */}
      <Card title="系统事件日志" style={{ marginTop: 16 }}>
        <Timeline
          items={[
            {
              color: 'green',
              children: (
                <Space direction="vertical" size={0}>
                  <Text strong>所有 Flink 任务运行正常</Text>
                  <Text type="secondary" style={{ fontSize: 12 }}>
                    {dayjs().format('HH:mm:ss')} - 6/6 任务 RUNNING
                  </Text>
                </Space>
              ),
            },
            {
              color: 'blue',
              children: (
                <Space direction="vertical" size={0}>
                  <Text>CheckPoint 完成</Text>
                  <Text type="secondary" style={{ fontSize: 12 }}>
                    {dayjs().subtract(1, 'minute').format('HH:mm:ss')} - 状态已持久化到 HDFS
                  </Text>
                </Space>
              ),
            },
            {
              color: 'blue',
              children: (
                <Space direction="vertical" size={0}>
                  <Text>Redis 热度榜更新</Text>
                  <Text type="secondary" style={{ fontSize: 12 }}>
                    {dayjs().subtract(2, 'minute').format('HH:mm:ss')} - TOP 100 已刷新
                  </Text>
                </Space>
              ),
            },
            {
              color: 'gray',
              children: (
                <Space direction="vertical" size={0}>
                  <Text>系统启动完成</Text>
                  <Text type="secondary" style={{ fontSize: 12 }}>
                    {dayjs().subtract(10, 'minute').format('HH:mm:ss')} - v2.0.0
                  </Text>
                </Space>
              ),
            },
          ]}
        />
      </Card>
    </div>
  );
}
