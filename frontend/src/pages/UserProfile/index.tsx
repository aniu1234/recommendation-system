import { useState } from 'react';
import {
  Card,
  Row,
  Col,
  Input,
  Button,
  Tag,
  Typography,
  Space,
  Descriptions,
  Progress,
  Radar,
  Empty,
  Spin,
  Statistic,
} from 'antd';
import {
  UserOutlined,
  SearchOutlined,
  AimOutlined,
  EnvironmentOutlined,
  BgColorsOutlined,
} from '@ant-design/icons';
import type { RecommendResult } from '../../types';
import { getRecommendations } from '../../api';

const { Title, Text } = Typography;

export default function UserProfilePage() {
  const [userId, setUserId] = useState('user_123');
  const [loading, setLoading] = useState(false);
  const [result, setResult] = useState<RecommendResult | null>(null);

  const fetchProfile = async () => {
    if (!userId) return;
    setLoading(true);
    try {
      const data = await getRecommendations(userId, 5, 'hybrid');
      setResult(data);
    } finally {
      setLoading(false);
    }
  };

  // Fetch on mount
  useState(() => {
    fetchProfile();
  });

  const profile = result?.userProfile;

  const colorRadarData = profile
    ? Object.entries(profile.colorScores).map(([key, val]) => ({
        label: key,
        value: val,
      }))
    : [];

  const originRadarData = profile
    ? Object.entries(profile.originScores).map(([key, val]) => ({
        label: key,
        value: val,
      }))
    : [];

  const styleRadarData = profile
    ? Object.entries(profile.styleScores).map(([key, val]) => ({
        label: key,
        value: val,
      }))
    : [];

  return (
    <div>
      <Card style={{ marginBottom: 16 }}>
        <Space>
          <Input
            prefix={<UserOutlined />}
            placeholder="输入用户ID"
            value={userId}
            onChange={(e) => setUserId(e.target.value)}
            style={{ width: 250 }}
            onPressEnter={fetchProfile}
          />
          <Button type="primary" icon={<SearchOutlined />} onClick={fetchProfile} loading={loading}>
            查询画像
          </Button>
        </Space>
      </Card>

      <Spin spinning={loading}>
        {profile ? (
          <>
            {/* Profile Summary */}
            <Card title={`用户画像 - ${userId}`} style={{ marginBottom: 16 }}>
              <Row gutter={24}>
                <Col xs={24} sm={6}>
                  <Statistic title="总行为数" value={profile.totalEvents} prefix={<AimOutlined />} />
                </Col>
                <Col xs={24} sm={6}>
                  <div>
                    <Text type="secondary">偏好颜色</Text>
                    <div style={{ marginTop: 8 }}>
                      <Tag icon={<BgColorsOutlined />} color="blue">
                        {profile.topColor}
                      </Tag>
                    </div>
                  </div>
                </Col>
                <Col xs={24} sm={6}>
                  <div>
                    <Text type="secondary">偏好产地</Text>
                    <div style={{ marginTop: 8 }}>
                      <Tag icon={<EnvironmentOutlined />} color="green">
                        {profile.topOrigin}
                      </Tag>
                    </div>
                  </div>
                </Col>
                <Col xs={24} sm={6}>
                  <div>
                    <Text type="secondary">偏好风格</Text>
                    <div style={{ marginTop: 8 }}>
                      <Tag icon={<AimOutlined />} color="purple">
                        {profile.topStyle}
                      </Tag>
                    </div>
                  </div>
                </Col>
              </Row>
            </Card>

            {/* Radar Charts */}
            <Row gutter={16}>
              <Col xs={24} md={8}>
                <Card title="颜色偏好分布">
                  <PreferenceChart data={colorRadarData} color="#1677ff" />
                </Card>
              </Col>
              <Col xs={24} md={8}>
                <Card title="产地偏好分布">
                  <PreferenceChart data={originRadarData} color="#52c41a" />
                </Card>
              </Col>
              <Col xs={24} md={8}>
                <Card title="风格偏好分布">
                  <PreferenceChart data={styleRadarData} color="#722ed1" />
                </Card>
              </Col>
            </Row>

            {/* Recent Recommendations */}
            <Card title="基于画像的推荐结果" style={{ marginTop: 16 }}>
              {result?.profileProducts && result.profileProducts.length > 0 ? (
                <Row gutter={[12, 12]}>
                  {result.profileProducts.map((p, idx) => (
                    <Col xs={24} sm={12} md={8} lg={6} key={p.productId}>
                      <Card
                        size="small"
                        hoverable
                        cover={
                          <div
                            style={{
                              height: 120,
                              background: '#f5f5f5',
                              display: 'flex',
                              alignItems: 'center',
                              justifyContent: 'center',
                            }}
                          >
                            <img
                              src={p.imageUrl}
                              alt={p.productName}
                              style={{ width: '100%', height: '100%', objectFit: 'cover' }}
                            />
                          </div>
                        }
                      >
                        <Text ellipsis style={{ fontSize: 12, display: 'block' }}>
                          #{idx + 1} {p.productName}
                        </Text>
                        <Text strong style={{ color: '#fa541c' }}>
                          ¥{p.price.toFixed(2)}
                        </Text>
                        {p.reason && (
                          <Tag style={{ marginTop: 4, fontSize: 11 }}>{p.reason}</Tag>
                        )}
                      </Card>
                    </Col>
                  ))}
                </Row>
              ) : (
                <Empty description="暂无推荐" />
              )}
            </Card>
          </>
        ) : (
          <Empty description="输入用户ID查询画像" />
        )}
      </Spin>
    </div>
  );
}

function PreferenceChart({
  data,
  color,
}: {
  data: { label: string; value: number }[];
  color: string;
}) {
  const maxVal = Math.max(...data.map((d) => d.value), 1);

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 12, padding: '8px 0' }}>
      {data.map((item) => {
        const pct = (item.value / maxVal) * 100;
        return (
          <div key={item.label}>
            <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 4 }}>
              <Text style={{ fontSize: 13 }}>{item.label}</Text>
              <Text type="secondary" style={{ fontSize: 12 }}>
                {item.value.toFixed(2)}
              </Text>
            </div>
            <Progress
              percent={pct}
              strokeColor={color}
              showInfo={false}
              size="small"
            />
          </div>
        );
      })}
    </div>
  );
}
