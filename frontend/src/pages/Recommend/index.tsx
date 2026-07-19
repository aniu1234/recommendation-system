import { useState, useEffect } from 'react';
import {
  Card,
  Col,
  Row,
  Input,
  Button,
  Select,
  Spin,
  Tag,
  Typography,
  Space,
  Empty,
  Rate,
  Tabs,
  Tooltip,
  message,
} from 'antd';
import {
  ThunderboltOutlined,
  FireOutlined,
  TeamOutlined,
  AimOutlined,
  ReloadOutlined,
  UserOutlined,
  TagOutlined,
} from '@ant-design/icons';
import type { RecommendResult, Product } from '../../types';
import { getRecommendations, recordBehavior } from '../../api';

const { Text, Title } = Typography;
const { TabPane } = Tabs;

const strategyOptions = [
  { value: 'hybrid', label: '混合推荐 (Hybrid)' },
  { value: 'hot', label: '热度推荐 (Hot)' },
  { value: 'collaborative', label: '协同过滤 (Collaborative)' },
  { value: 'profile', label: '画像推荐 (Profile)' },
];

export default function Recommend() {
  const [userId, setUserId] = useState('user_123');
  const [strategy, setStrategy] = useState('hybrid');
  const [loading, setLoading] = useState(false);
  const [result, setResult] = useState<RecommendResult | null>(null);

  const fetchRecommendations = async () => {
    if (!userId) {
      message.warning('请输入用户ID');
      return;
    }
    setLoading(true);
    try {
      const data = await getRecommendations(userId, 10, strategy);
      setResult(data);
    } catch (e) {
      message.error('获取推荐失败');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchRecommendations();
  }, []);

  const handleBehavior = async (productId: number, action: number) => {
    await recordBehavior(userId, productId, action);
    message.success('行为已记录');
  };

  return (
    <div>
      {/* Control Bar */}
      <Card style={{ marginBottom: 16 }}>
        <Row gutter={16} align="middle">
          <Col flex="auto">
            <Space>
              <Input
                prefix={<UserOutlined />}
                placeholder="输入用户ID"
                value={userId}
                onChange={(e) => setUserId(e.target.value)}
                style={{ width: 200 }}
                onPressEnter={fetchRecommendations}
              />
              <Select
                value={strategy}
                onChange={setStrategy}
                options={strategyOptions}
                style={{ width: 220 }}
              />
              <Button
                type="primary"
                icon={<ThunderboltOutlined />}
                onClick={fetchRecommendations}
                loading={loading}
              >
                生成推荐
              </Button>
              <Button
                icon={<ReloadOutlined />}
                onClick={() => setUserId(`user_${Math.floor(Math.random() * 2000) + 1}`)}
              >
                随机用户
              </Button>
            </Space>
          </Col>
        </Row>
        {result?.userProfile && (
          <Row gutter={16} style={{ marginTop: 16 }}>
            <Col span={24}>
              <div
                style={{
                  background: '#fafafa',
                  padding: 16,
                  borderRadius: 8,
                  border: '1px solid #f0f0f0',
                }}
              >
                <Title level={5} style={{ marginBottom: 12 }}>
                  用户画像 - {userId}
                </Title>
                <Row gutter={24}>
                  <Col span={6}>
                    <Text type="secondary">偏好颜色: </Text>
                    <Tag color="blue">{result.userProfile.topColor}</Tag>
                  </Col>
                  <Col span={6}>
                    <Text type="secondary">偏好产地: </Text>
                    <Tag color="green">{result.userProfile.topOrigin}</Tag>
                  </Col>
                  <Col span={6}>
                    <Text type="secondary">偏好风格: </Text>
                    <Tag color="purple">{result.userProfile.topStyle}</Tag>
                  </Col>
                  <Col span={6}>
                    <Text type="secondary">总行为数: </Text>
                    <Text strong>{result.userProfile.totalEvents}</Text>
                  </Col>
                </Row>
              </div>
            </Col>
          </Row>
        )}
      </Card>

      <Spin spinning={loading}>
        {result ? (
          <Tabs defaultActiveKey="hybrid">
            <TabPane
              tab={
                <span>
                  <AimOutlined /> 混合推荐
                </span>
              }
              key="hybrid"
            >
              <ProductGrid
                products={result.hybridProducts}
                onBehavior={handleBehavior}
                color="#1677ff"
              />
            </TabPane>
            <TabPane
              tab={
                <span>
                  <FireOutlined /> 热度推荐
                </span>
              }
              key="hot"
            >
              <ProductGrid
                products={result.hotProducts}
                onBehavior={handleBehavior}
                color="#fa541c"
              />
            </TabPane>
            <TabPane
              tab={
                <span>
                  <TeamOutlined /> 协同过滤
                </span>
              }
              key="cf"
            >
              <ProductGrid
                products={result.collaborativeProducts}
                onBehavior={handleBehavior}
                color="#52c41a"
              />
            </TabPane>
            <TabPane
              tab={
                <span>
                  <TagOutlined /> 画像推荐
                </span>
              }
              key="profile"
            >
              <ProductGrid
                products={result.profileProducts}
                onBehavior={handleBehavior}
                color="#722ed1"
              />
            </TabPane>
          </Tabs>
        ) : (
          <Empty description="点击生成推荐" />
        )}
      </Spin>
    </div>
  );
}
function ProductGrid({
  products,
  onBehavior,
  color,
}: {
  products: Product[];
  onBehavior: (productId: number, action: number) => void;
  color: string;
}) {
  if (!products || products.length === 0) {
    return <Empty description="暂无推荐结果" />;
  }

  return (
    <Row gutter={[16, 16]}>
      {products.map((product, idx) => (
        <Col xs={24} sm={12} md={8} lg={6} key={product.productId}>
          <Card
            hoverable
            size="small"
            cover={
              <div
                style={{
                  height: 180,
                  background: `linear-gradient(135deg, ${color}15 0%, ${color}05 100%)`,
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  position: 'relative',
                }}
              >
                {product.imageUrl ? (
                  <img
                    src={product.imageUrl}
                    alt={product.productName}
                    style={{ width: '100%', height: '100%', objectFit: 'cover' }}
                  />
                ) : (
                  <FireOutlined style={{ fontSize: 48, color: color + '40' }} />
                )}
                {idx < 3 && (
                  <Tag
                    color={color}
                    style={{
                      position: 'absolute',
                      top: 8,
                      left: 8,
                      borderRadius: '50%',
                      width: 28,
                      height: 28,
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      fontWeight: 700,
                    }}
                  >
                    {idx + 1}
                  </Tag>
                )}
              </div>
            }
            actions={[
              <Tooltip title="点击" key="click">
                <Button
                  type="text"
                  size="small"
                  icon={<FireOutlined />}
                  onClick={() => onBehavior(product.productId, 2)}
                />
              </Tooltip>,
              <Tooltip title="收藏" key="collect">
                <Button
                  type="text"
                  size="small"
                  icon={<AimOutlined />}
                  onClick={() => onBehavior(product.productId, 3)}
                />
              </Tooltip>,
              <Tooltip title="购买" key="purchase">
                <Button
                  type="text"
                  size="small"
                  icon={<ThunderboltOutlined />}
                  onClick={() => onBehavior(product.productId, 4)}
                />
              </Tooltip>,
            ]}
          >
            <Card.Meta
              title={
                <Space direction="vertical" size={0} style={{ width: '100%' }}>
                  <Text ellipsis style={{ fontSize: 13, maxWidth: '100%' }}>
                    {product.productName}
                  </Text>
                  <Text strong style={{ color }}>
                    ¥{product.price.toFixed(2)}
                  </Text>
                </Space>
              }
              description={
                <div>
                  <div style={{ marginBottom: 4 }}>
                    <Tag style={{ fontSize: 11 }}>{product.categoryName}</Tag>
                    <Tag color={color} style={{ fontSize: 11 }}>
                      {product.style}
                    </Tag>
                  </div>
                  {product.reason && (
                    <Tooltip title={product.reason}>
                      <Text
                        type="secondary"
                        style={{ fontSize: 11, display: 'block', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}
                      >
                        {product.reason}
                      </Text>
                    </Tooltip>
                  )}
                  <div style={{ marginTop: 4 }}>
                    <Rate
                      disabled
                      allowHalf
                      value={Math.min(5, (product.recommendScore / 200))}
                      style={{ fontSize: 12 }}
                    />
                  </div>
                </div>
              }
            />
          </Card>
        </Col>
      ))}
    </Row>
  );
}
