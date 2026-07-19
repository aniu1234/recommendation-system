import {
  Alert,
  App as AntApp,
  Badge,
  Button,
  Card,
  Col,
  Divider,
  Empty,
  Flex,
  Form,
  Input,
  InputNumber,
  Layout,
  List,
  Popconfirm,
  Popover,
  Progress,
  Row,
  Segmented,
  Select,
  Skeleton,
  Slider,
  Space,
  Statistic,
  Switch,
  Table,
  Tag,
  Timeline,
  Tooltip,
  Typography
} from 'antd';
import type { ColumnsType } from 'antd/es/table';
import {
  ApiOutlined,
  ApartmentOutlined,
  BarChartOutlined,
  BranchesOutlined,
  CheckCircleOutlined,
  CloudServerOutlined,
  ControlOutlined,
  DashboardOutlined,
  DatabaseOutlined,
  DeploymentUnitOutlined,
  ExperimentOutlined,
  FireOutlined,
  FundProjectionScreenOutlined,
  HistoryOutlined,
  InfoCircleOutlined,
  NodeIndexOutlined,
  PlayCircleOutlined,
  RadarChartOutlined,
  ReloadOutlined,
  RollbackOutlined,
  SafetyCertificateOutlined,
  SaveOutlined,
  ThunderboltOutlined
} from '@ant-design/icons';
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  fetchDashboard,
  fetchEngineOverview,
  fetchProducts,
  fetchStrategyPolicy,
  fetchStrategyPolicyHistory,
  postBehavior,
  postRecommendation,
  publishStrategyPolicy,
  rollbackStrategyPolicy
} from './services/api';
import type {
  AdapterStatus,
  BehaviorEvent,
  Dashboard,
  EngineLayer,
  EngineOverview,
  Experiment,
  PipelineStage,
  Product,
  RecallChannel,
  RecommendQuery,
  RecommendResult,
  StrategyPolicy,
  StrategyPolicyDraft
} from './types/api';

const { Header, Content, Sider } = Layout;
const { Text, Title } = Typography;

const users = ['user_demo_1', 'user_demo_2', 'user_demo_3', 'user_1208', 'vip_9001'];
const scenes = [
  { label: '首页 Feed', value: 'home-feed' },
  { label: '商品详情', value: 'detail-related' },
  { label: '购物车加购', value: 'cart-upsell' },
  { label: '搜索结果', value: 'search-rank' }
];
const strategies = [
  { label: '融合', value: 'hybrid' },
  { label: '热榜', value: 'hot' },
  { label: '协同', value: 'collaborative' },
  { label: '画像', value: 'profile' },
  { label: '向量', value: 'vector' }
];
const actions = [
  { label: '浏览', value: 'browse' },
  { label: '点击', value: 'click' },
  { label: '收藏', value: 'collect' },
  { label: '购买', value: 'purchase' },
  { label: '屏蔽', value: 'dislike' }
];
const actionMeta: Record<string, { label: string; color: string }> = {
  browse: { label: '浏览', color: 'default' },
  click: { label: '点击', color: 'blue' },
  collect: { label: '收藏', color: 'purple' },
  purchase: { label: '购买', color: 'success' },
  dislike: { label: '屏蔽', color: 'error' }
};
const AUTO_REFRESH_INTERVAL_MS = 10_000;

function App() {
  const { message } = AntApp.useApp();
  const [dashboard, setDashboard] = useState<Dashboard>();
  const [overview, setOverview] = useState<EngineOverview>();
  const [products, setProducts] = useState<Product[]>([]);
  const [recommendation, setRecommendation] = useState<RecommendResult>();
  const [policy, setPolicy] = useState<StrategyPolicy>();
  const [policyHistory, setPolicyHistory] = useState<StrategyPolicy[]>([]);
  const [policyPublishing, setPolicyPublishing] = useState(false);
  const [loading, setLoading] = useState(true);
  const [running, setRunning] = useState(false);
  const [eventSubmitting, setEventSubmitting] = useState(false);
  const [productActionKey, setProductActionKey] = useState<string>();
  const [runtimeRefreshing, setRuntimeRefreshing] = useState(false);
  const [lastRuntimeRefreshAt, setLastRuntimeRefreshAt] = useState<number>();
  const [activeSection, setActiveSection] = useState('overview');
  const [eventProductId, setEventProductId] = useState<number>(1);
  const [eventAction, setEventAction] = useState<string>('click');
  const [adminToken, setAdminToken] = useState(() => window.sessionStorage.getItem('rec-admin-token') || '');
  const [query, setQuery] = useState<RecommendQuery>({
    userId: 'user_demo_1',
    scene: 'home-feed',
    strategy: 'hybrid',
    topN: 8
  });
  const runtimeRefreshInFlight = useRef(false);
  const initialization = useRef<Promise<void>>();

  const loadBase = useCallback(async () => {
    const [dashboardData, overviewData, productData, policyData, policyHistoryData] = await Promise.all([
      fetchDashboard(),
      fetchEngineOverview(),
      fetchProducts(36),
      fetchStrategyPolicy(),
      fetchStrategyPolicyHistory()
    ]);
    setDashboard(dashboardData);
    setOverview(overviewData);
    setProducts(productData);
    setPolicy(policyData);
    setPolicyHistory(policyHistoryData);
    setLastRuntimeRefreshAt(Date.now());
    setEventProductId((current) => productData.some((product) => product.productId === current)
      ? current
      : productData[0]?.productId || 0);
  }, []);

  const refreshRuntime = useCallback(async (showFeedback = false) => {
    if (runtimeRefreshInFlight.current) {
      return;
    }
    runtimeRefreshInFlight.current = true;
    setRuntimeRefreshing(true);
    try {
      const [dashboardData, overviewData] = await Promise.all([
        fetchDashboard(),
        fetchEngineOverview()
      ]);
      setDashboard(dashboardData);
      setOverview(overviewData);
      setLastRuntimeRefreshAt(Date.now());
      if (showFeedback) {
        message.success('运行数据已刷新');
      }
    } catch (error) {
      if (showFeedback) {
        message.error(error instanceof Error ? error.message : '运行数据刷新失败');
      }
    } finally {
      runtimeRefreshInFlight.current = false;
      setRuntimeRefreshing(false);
    }
  }, [message]);

  const runRecommendation = useCallback(
    async (nextQuery = query) => {
      setRunning(true);
      try {
        const result = await postRecommendation(nextQuery);
        setRecommendation(result);
      } catch (error) {
        message.error(error instanceof Error ? error.message : '推荐请求失败');
      } finally {
        setRunning(false);
      }
    },
    [message, query]
  );

  useEffect(() => {
    let mounted = true;
    setLoading(true);
    const task = initialization.current || Promise.all([loadBase(), runRecommendation(query)])
      .then(() => refreshRuntime());
    initialization.current = task;
    task
      .catch((error) => {
        if (mounted) {
          message.error(error instanceof Error ? error.message : '控制台数据加载失败');
        }
      })
      .finally(() => mounted && setLoading(false));
    return () => {
      mounted = false;
    };
  }, []);

  useEffect(() => {
    const timer = window.setInterval(() => {
      void refreshRuntime();
    }, AUTO_REFRESH_INTERVAL_MS);
    return () => window.clearInterval(timer);
  }, [refreshRuntime]);

  useEffect(() => {
    if (loading || typeof IntersectionObserver === 'undefined') {
      return;
    }
    const sections = ['overview', 'recommendation', 'governance', 'features']
      .map((id) => document.getElementById(id))
      .filter((section): section is HTMLElement => Boolean(section));
    const observer = new IntersectionObserver(
      (entries) => {
        const visible = entries.find((entry) => entry.isIntersecting);
        if (visible?.target.id) {
          setActiveSection(visible.target.id);
        }
      },
      { rootMargin: '-18% 0px -70%', threshold: 0.01 }
    );
    sections.forEach((section) => observer.observe(section));
    return () => observer.disconnect();
  }, [loading]);

  const selectedProduct = useMemo(
    () => products.find((product) => product.productId === eventProductId),
    [eventProductId, products]
  );

  const submitQuery = async () => {
    await runRecommendation(query);
    await refreshRuntime();
  };

  const simulateEvent = async () => {
    if (!eventProductId) {
      message.warning('请选择商品');
      return;
    }
    setEventSubmitting(true);
    try {
      await postBehavior({
        userId: query.userId,
        productId: eventProductId,
        action: eventAction,
        scene: query.scene
      });
      message.success('行为事件已写入推荐链路');
      await runRecommendation(query);
      await refreshRuntime();
    } catch (error) {
      message.error(error instanceof Error ? error.message : '行为写入失败');
    } finally {
      setEventSubmitting(false);
    }
  };

  const recordProductBehavior = async (product: Product, action: string) => {
    setEventProductId(product.productId);
    setEventAction(action);
    setProductActionKey(`${product.productId}:${action}`);
    try {
      await postBehavior({
        userId: query.userId,
        productId: product.productId,
        action,
        scene: query.scene
      });
      message.success(`${product.productName}·${actionMeta[action]?.label || action}行为已写入`);
      await runRecommendation(query);
      await refreshRuntime();
    } catch (error) {
      message.error(error instanceof Error ? error.message : '行为写入失败');
    } finally {
      setProductActionKey(undefined);
    }
  };

  const publishPolicy = async (draft: StrategyPolicyDraft) => {
    setPolicyPublishing(true);
    try {
      const next = await publishStrategyPolicy(draft);
      setPolicy(next);
      message.success(`${next.version} 已发布并生效`);
      await runRecommendation(query);
      await loadBase();
    } catch (error) {
      message.error(error instanceof Error ? error.message : '策略发布失败');
    } finally {
      setPolicyPublishing(false);
    }
  };

  const rollbackPolicy = async (version: string) => {
    setPolicyPublishing(true);
    try {
      const next = await rollbackStrategyPolicy(version);
      setPolicy(next);
      message.success(`已基于 ${version} 生成回滚版本 ${next.version}`);
      await runRecommendation(query);
      await loadBase();
    } catch (error) {
      message.error(error instanceof Error ? error.message : '策略回滚失败');
    } finally {
      setPolicyPublishing(false);
    }
  };

  return (
    <Layout className="shell">
        <Sider width={260} className="sider">
          <div className="brand">
            <div className="brand-mark">
              <RadarChartOutlined />
            </div>
            <div>
              <Text className="brand-title">RecEngine</Text>
              <Text className="brand-subtitle">Product Console</Text>
            </div>
          </div>
          <div className="nav-block">
            <NavItem icon={<DashboardOutlined />} label="实时总览" href="#overview" active={activeSection === 'overview'} onNavigate={() => setActiveSection('overview')} />
            <NavItem icon={<BranchesOutlined />} label="推荐链路" href="#recommendation" active={activeSection === 'recommendation'} onNavigate={() => setActiveSection('recommendation')} />
            <NavItem icon={<ExperimentOutlined />} label="实验治理" href="#governance" active={activeSection === 'governance'} onNavigate={() => setActiveSection('governance')} />
            <NavItem icon={<DatabaseOutlined />} label="特征资产" href="#features" active={activeSection === 'features'} onNavigate={() => setActiveSection('features')} />
          </div>
          <div className="sider-footer">
            <Text>Serving Mode</Text>
            <Tag color="blue">runtime-aware fallback</Tag>
          </div>
        </Sider>

        <Layout>
          <Header className="header">
            <Flex justify="space-between" align="center" className="header-inner">
              <div className="header-copy">
                <Title level={3} className="page-title">
                  推荐技术架构引擎控制台
                </Title>
                <Text type="secondary">Kafka / Flink / Redis / HBase + 进程内 Vector / Ranker 示例</Text>
              </div>
              <div className="header-actions">
                <Input.Password
                  className="header-token"
                  aria-label="管理令牌"
                  placeholder="管理令牌（Docker 模式）"
                  value={adminToken}
                  onChange={(event) => {
                    const value = event.target.value;
                    setAdminToken(value);
                    if (value) window.sessionStorage.setItem('rec-admin-token', value);
                    else window.sessionStorage.removeItem('rec-admin-token');
                  }}
                />
                <Space size={[6, 6]} wrap className="header-statuses">
                  <StatusTag name="Kafka" enabled={overview?.adapters.find((item) => item.name === 'Kafka')?.healthy} />
                  <StatusTag name="Redis" enabled={dashboard?.systemStatus.redisConnected} optional />
                  <Tag>Vector · embedded</Tag>
                </Space>
                <Space.Compact className="header-primary-actions">
                  <Tooltip title={`每 10 秒自动刷新；最近更新 ${formatClock(lastRuntimeRefreshAt)}`}>
                    <Button aria-label="刷新运行数据" icon={<ReloadOutlined />} loading={runtimeRefreshing} onClick={() => void refreshRuntime(true)}>
                      刷新
                    </Button>
                  </Tooltip>
                  <Button className="header-run" icon={<PlayCircleOutlined />} type="primary" loading={running} onClick={submitQuery}>
                    运行推荐
                  </Button>
                </Space.Compact>
              </div>
            </Flex>
          </Header>

          <Content className="content">
            {loading ? (
              <Skeleton active paragraph={{ rows: 12 }} />
            ) : (
              <>
                <Row gutter={[16, 16]} id="overview" className="page-section">
                  <Col xs={24} xl={6}>
                    <ControlPanel
                      query={query}
                      products={products}
                      selectedProduct={selectedProduct}
                      eventProductId={eventProductId}
                      eventAction={eventAction}
                      onQueryChange={setQuery}
                      onProductChange={setEventProductId}
                      onActionChange={setEventAction}
                      onRun={submitQuery}
                      onSimulate={simulateEvent}
                      running={running}
                      eventSubmitting={eventSubmitting}
                    />
                  </Col>

                  <Col xs={24} xl={18}>
                    <KpiRow dashboard={dashboard} recommendation={recommendation} />

                    <Row gutter={[16, 16]} className="main-row page-section" id="recommendation">
                      <Col xs={24} xxl={15}>
                        <RecommendationPanel
                          recommendation={recommendation}
                          onBehavior={recordProductBehavior}
                          productActionKey={productActionKey}
                        />
                      </Col>
                      <Col xs={24} xxl={9}>
                        <PipelinePanel recommendation={recommendation} />
                      </Col>
                    </Row>
                  </Col>
                </Row>

                <Row gutter={[16, 16]} className="main-row page-section" id="governance">
                  <Col span={24}>
                    <StrategyPolicyPanel
                      policy={policy}
                      history={policyHistory}
                      publishing={policyPublishing}
                      onPublish={publishPolicy}
                      onRollback={rollbackPolicy}
                    />
                  </Col>
                </Row>

                <Row gutter={[16, 16]} className="main-row page-section" id="features">
                  <Col xs={24} xl={8}>
                    <RecallPanel channels={recommendation?.recallChannels || []} />
                  </Col>
                  <Col xs={24} xl={8}>
                    <ExperimentPanel experiments={overview?.experiments || []} />
                  </Col>
                  <Col xs={24} xl={8}>
                    <ProfilePanel recommendation={recommendation} />
                  </Col>
                </Row>

                <Row gutter={[16, 16]} className="main-row">
                  <Col xs={24} xl={10}>
                    <ArchitecturePanel layers={overview?.layers || []} adapters={overview?.adapters || []} />
                  </Col>
                  <Col xs={24} xl={8}>
                    <DistributionPanel dashboard={dashboard} />
                  </Col>
                  <Col xs={24} xl={6}>
                    <RecentEventsPanel events={overview?.recentEvents || []} />
                  </Col>
                </Row>
              </>
            )}
          </Content>
        </Layout>
    </Layout>
  );
}

function NavItem({
  icon,
  label,
  href,
  active,
  onNavigate
}: {
  icon: React.ReactNode;
  label: string;
  href: string;
  active?: boolean;
  onNavigate: () => void;
}) {
  return (
    <a className={`nav-item ${active ? 'active' : ''}`} href={href} onClick={onNavigate} aria-current={active ? 'page' : undefined}>
      {icon}
      <span>{label}</span>
    </a>
  );
}

function StatusTag({ name, enabled, optional }: { name: string; enabled?: boolean; optional?: boolean }) {
  const color = enabled ? 'success' : optional ? 'default' : 'warning';
  return (
    <Tag color={color} icon={enabled ? <CheckCircleOutlined /> : undefined}>
      {name}
    </Tag>
  );
}

function ControlPanel(props: {
  query: RecommendQuery;
  products: Product[];
  selectedProduct?: Product;
  eventProductId: number;
  eventAction: string;
  running: boolean;
  eventSubmitting: boolean;
  onQueryChange: (query: RecommendQuery) => void;
  onProductChange: (id: number) => void;
  onActionChange: (action: string) => void;
  onRun: () => void;
  onSimulate: () => void;
}) {
  return (
    <Card className="tool-card" title={<CardTitle icon={<ControlOutlined />} title="推荐调度台" />}>
      <Form layout="vertical">
        <Form.Item label="用户">
          <Select
            value={props.query.userId}
            options={users.map((user) => ({ label: user, value: user }))}
            onChange={(userId) => props.onQueryChange({ ...props.query, userId })}
          />
        </Form.Item>
        <Form.Item label="场景">
          <Select
            value={props.query.scene}
            options={scenes}
            onChange={(scene) => props.onQueryChange({ ...props.query, scene })}
          />
        </Form.Item>
        <Form.Item label="策略">
          <Segmented
            className="compact-segmented"
            block
            value={props.query.strategy}
            options={strategies}
            onChange={(strategy) => props.onQueryChange({ ...props.query, strategy: String(strategy) })}
          />
        </Form.Item>
        <Form.Item label={`返回数量：${props.query.topN}`}>
          <Slider
            min={4}
            max={12}
            value={props.query.topN}
            onChange={(topN) => props.onQueryChange({ ...props.query, topN })}
          />
        </Form.Item>
        <Button block type="primary" icon={<ThunderboltOutlined />} loading={props.running} onClick={props.onRun}>
          重新计算推荐
        </Button>
      </Form>

      <Divider />

      <Space direction="vertical" size={12} className="full-width">
        <Text strong>行为事件模拟</Text>
        <Select
          showSearch
          value={props.eventProductId}
          optionFilterProp="label"
          options={props.products.map((product) => ({
            label: `${product.productName} · ${product.categoryName}`,
            value: product.productId
          }))}
          onChange={props.onProductChange}
        />
        <Segmented
          className="compact-segmented"
          block
          value={props.eventAction}
          options={actions}
          onChange={(action) => props.onActionChange(String(action))}
        />
        {props.selectedProduct && (
          <div className="selected-product">
            <Text strong>{props.selectedProduct.productName}</Text>
            <Text type="secondary">{props.selectedProduct.categoryName} / {props.selectedProduct.style}</Text>
          </div>
        )}
        <Button block icon={<ApiOutlined />} loading={props.eventSubmitting} onClick={props.onSimulate}>
          写入行为链路
        </Button>
      </Space>
    </Card>
  );
}

function KpiRow({ dashboard, recommendation }: { dashboard?: Dashboard; recommendation?: RecommendResult }) {
  const counters = [
    { label: '启动后事件', value: dashboard?.totalEvents || 0, suffix: '', icon: <BarChartOutlined /> },
    { label: '当前分钟', value: dashboard?.eventsPerMinute || 0, suffix: '/min', icon: <ThunderboltOutlined /> },
    { label: '推荐请求', value: dashboard?.recommendationRequests || 0, suffix: '', icon: <FundProjectionScreenOutlined /> },
    { label: '缓存命中', value: (dashboard?.recommendationCacheHitRate || 0) * 100, suffix: '%', icon: <SaveOutlined />, precision: 1 },
    { label: '推荐 P95', value: dashboard?.p95RecommendationLatencyMs || 0, suffix: 'ms', icon: <CloudServerOutlined /> },
    { label: '推荐延迟', value: recommendation?.latencyMs || 0, suffix: 'ms', icon: <CloudServerOutlined /> }
  ];

  return (
    <Row gutter={[16, 16]}>
      {counters.map((item) => (
        <Col xs={12} lg={8} xxl={4} key={item.label}>
          <Card className="metric-card">
            <Space align="start" className="metric-content">
              <div className="metric-icon">{item.icon}</div>
              <Statistic
                title={item.label}
                value={item.value}
                precision={item.precision || 0}
                suffix={item.suffix}
              />
            </Space>
          </Card>
        </Col>
      ))}
    </Row>
  );
}

function StrategyPolicyPanel(props: {
  policy?: StrategyPolicy;
  history: StrategyPolicy[];
  publishing: boolean;
  onPublish: (draft: StrategyPolicyDraft) => void;
  onRollback: (version: string) => void;
}) {
  const [draft, setDraft] = useState<StrategyPolicyDraft>();

  useEffect(() => {
    if (!props.policy) {
      return;
    }
    const { version: _version, status: _status, updatedBy: _updatedBy, updatedAt: _updatedAt, ...editable } = props.policy;
    setDraft({ ...editable, operator: 'console-admin' });
  }, [props.policy]);

  if (!props.policy || !draft) {
    return null;
  }

  const updateDraft = <K extends keyof StrategyPolicyDraft>(field: K, value: StrategyPolicyDraft[K]) => {
    setDraft((current) => current ? { ...current, [field]: value } : current);
  };
  const weightSum = draft.hotWeight + draft.cfWeight + draft.profileWeight + draft.vectorWeight;
  const weightsValid = Math.abs(weightSum - 1) <= 0.001;
  const columns: ColumnsType<StrategyPolicy> = [
    {
      title: '版本',
      dataIndex: 'version',
      width: 116,
      render: (value: string, record) => <Tag color={record.status === 'active' ? 'success' : 'default'}>{value}</Tag>
    },
    { title: '策略名称', dataIndex: 'name', ellipsis: true },
    { title: '模型', dataIndex: 'modelVersion', width: 160, ellipsis: true },
    { title: '操作人', dataIndex: 'updatedBy', width: 110 },
    {
      title: '发布时间',
      dataIndex: 'updatedAt',
      width: 170,
      render: (value: number) => new Date(value).toLocaleString('zh-CN', { hour12: false })
    },
    {
      title: '操作',
      key: 'action',
      width: 86,
      render: (_, record) => record.status === 'active' ? <Text type="secondary">生效中</Text> : (
        <Popconfirm
          title={`回滚到 ${record.version}`}
          description="系统会生成一个新的策略版本，不会覆盖历史记录。"
          onConfirm={() => props.onRollback(record.version)}
        >
          <Button type="text" size="small" icon={<RollbackOutlined />}>回滚</Button>
        </Popconfirm>
      )
    }
  ];

  return (
    <Card
      className="panel-card policy-card"
      title={<CardTitle icon={<DeploymentUnitOutlined />} title="推荐策略中心" />}
      extra={<Space><Tag color="success">{props.policy.version}</Tag><Text type="secondary">当前生效</Text></Space>}
    >
      <div className="policy-layout">
        <section className="policy-section">
          <Flex justify="space-between" align="center" className="section-heading">
            <div>
              <Text strong>召回与排序权重</Text>
              <div className="muted-line">四路权重总和必须为 100%</div>
            </div>
            <Tag color={weightsValid ? 'success' : 'error'}>{(weightSum * 100).toFixed(0)}%</Tag>
          </Flex>
          <div className="weight-grid">
            <PolicyWeight label="实时热榜" value={draft.hotWeight} onChange={(value) => updateDraft('hotWeight', value)} />
            <PolicyWeight label="协同过滤" value={draft.cfWeight} onChange={(value) => updateDraft('cfWeight', value)} />
            <PolicyWeight label="画像匹配" value={draft.profileWeight} onChange={(value) => updateDraft('profileWeight', value)} />
            <PolicyWeight label="向量近邻" value={draft.vectorWeight} onChange={(value) => updateDraft('vectorWeight', value)} />
          </div>
          {!weightsValid && <Alert type="error" showIcon message="当前权重之和不等于 100%，发布已锁定" />}
        </section>

        <section className="policy-section">
          <Flex align="center" gap={8} className="section-heading">
            <SafetyCertificateOutlined />
            <Text strong>流量护栏</Text>
          </Flex>
          <div className="guardrail-grid">
            <PolicyNumber label="业务增益" value={draft.businessBoost * 100} suffix="%" min={0} max={30} onChange={(value) => updateDraft('businessBoost', value / 100)} />
            <PolicyNumber label="探索流量" value={draft.explorationRate * 100} suffix="%" min={0} max={40} onChange={(value) => updateDraft('explorationRate', value / 100)} />
            <PolicyNumber label="多样性惩罚" value={draft.diversityPenalty * 100} suffix="%" min={0} max={100} onChange={(value) => updateDraft('diversityPenalty', value / 100)} />
            <PolicyNumber label="单类目上限" value={draft.maxPerCategory} suffix="个" min={1} max={10} onChange={(value) => updateDraft('maxPerCategory', value)} />
            <PolicyNumber label="候选集倍数" value={draft.candidateMultiplier} suffix="x" min={2} max={8} onChange={(value) => updateDraft('candidateMultiplier', value)} />
            <PolicyNumber label="缓存 TTL" value={draft.cacheTtlSeconds} suffix="s" min={30} max={3600} step={30} onChange={(value) => updateDraft('cacheTtlSeconds', value)} />
          </div>
          <Flex justify="space-between" align="center" className="switch-row">
            <div>
              <Text>过滤已交互商品</Text>
              <div className="muted-line">避免短期内重复曝光与购买后继续推荐</div>
            </div>
            <Switch checked={draft.filterInteracted} onChange={(value) => updateDraft('filterInteracted', value)} />
          </Flex>
        </section>

        <section className="policy-section publish-section">
          <Flex align="center" gap={8} className="section-heading">
            <SaveOutlined />
            <Text strong>发布信息</Text>
          </Flex>
          <Space direction="vertical" size={10} className="full-width">
            <Input value={draft.name} onChange={(event) => updateDraft('name', event.target.value)} placeholder="策略名称" />
            <Input value={draft.modelVersion} onChange={(event) => updateDraft('modelVersion', event.target.value)} placeholder="模型版本" />
            <Input.TextArea value={draft.notes} rows={2} onChange={(event) => updateDraft('notes', event.target.value)} placeholder="发布说明" />
            <Button
              block
              type="primary"
              icon={<SaveOutlined />}
              disabled={!weightsValid || !draft.name.trim() || !draft.modelVersion.trim()}
              loading={props.publishing}
              onClick={() => props.onPublish(draft)}
            >
              校验并发布
            </Button>
          </Space>
        </section>
      </div>

      <Divider />
      <Flex align="center" justify="space-between" gap={8} className="history-title">
        <Space size={8}>
          <HistoryOutlined />
          <Text strong>版本记录</Text>
        </Space>
        <Text type="secondary" className="table-scroll-hint">左右滑动查看完整记录</Text>
      </Flex>
      <Table
        className="policy-history"
        rowKey="version"
        size="small"
        pagination={false}
        columns={columns}
        dataSource={props.history.slice(0, 5)}
        scroll={{ x: 760 }}
      />
    </Card>
  );
}

function PolicyWeight({ label, value, onChange }: { label: string; value: number; onChange: (value: number) => void }) {
  return (
    <div className="weight-control">
      <Flex justify="space-between"><Text>{label}</Text><Text strong>{Math.round(value * 100)}%</Text></Flex>
      <Slider min={0} max={1} step={0.01} value={value} tooltip={{ formatter: (next) => `${Math.round((next || 0) * 100)}%` }} onChange={onChange} />
    </div>
  );
}

function PolicyNumber(props: {
  label: string;
  value: number;
  suffix: string;
  min: number;
  max: number;
  step?: number;
  onChange: (value: number) => void;
}) {
  return (
    <label className="policy-number">
      <Text type="secondary">{props.label}</Text>
      <InputNumber
        min={props.min}
        max={props.max}
        step={props.step || 1}
        value={Number(props.value.toFixed(2))}
        onChange={(value) => props.onChange(Number(value || 0))}
      />
      <span className="policy-number-suffix" aria-hidden="true">{props.suffix}</span>
    </label>
  );
}

function RecommendationPanel({
  recommendation,
  onBehavior,
  productActionKey
}: {
  recommendation?: RecommendResult;
  onBehavior: (product: Product, action: string) => void;
  productActionKey?: string;
}) {
  const products = recommendation?.hybridProducts || [];
  return (
    <Card
      className="panel-card recommendation-card"
      title={<CardTitle icon={<FireOutlined />} title="在线推荐结果" />}
      extra={recommendation && (
        <Space size={6} className="request-meta">
          <Tag color="blue">{recommendation.policyVersion}</Tag>
          <Tooltip title={`请求 ID：${recommendation.requestId}`}>
            <Text code className="request-id">{recommendation.requestId}</Text>
          </Tooltip>
        </Space>
      )}
    >
      <div className="product-grid">
        {products.length ? products.map((product, index) => (
          <ProductTile key={product.productId} product={product} rank={index + 1} onBehavior={onBehavior} productActionKey={productActionKey} />
        )) : (
          <Empty className="panel-empty" image={Empty.PRESENTED_IMAGE_SIMPLE} description="当前策略没有返回商品，请调整策略或用户后重试" />
        )}
      </div>
    </Card>
  );
}

function ProductTile({
  product,
  rank,
  onBehavior,
  productActionKey
}: {
  product: Product;
  rank: number;
  onBehavior: (product: Product, action: string) => void;
  productActionKey?: string;
}) {
  const busy = Boolean(productActionKey);
  const actionButton = (action: string, label: string, primary = false) => {
    const actionKey = `${product.productId}:${action}`;
    return (
      <Button
        aria-label={`${product.productName} ${label}`}
        size="small"
        type={primary ? 'primary' : 'default'}
        loading={productActionKey === actionKey}
        disabled={busy && productActionKey !== actionKey}
        onClick={() => onBehavior(product, action)}
      >
        {label}
      </Button>
    );
  };
  return (
    <div className="product-tile">
      <div className={`product-art category-${product.categoryId}`}>
        <span>{product.categoryName.slice(0, 2)}</span>
        <Badge count={`#${rank}`} className="rank-badge" />
      </div>
      <div className="product-body">
        <Flex justify="space-between" align="start" gap={8} className="product-heading">
          <div className="product-name">
            <Text strong>{product.productName}</Text>
            <div className="muted-line">{product.categoryName} / {product.style}</div>
          </div>
          <Text strong className="product-price">￥{product.price.toFixed(0)}</Text>
        </Flex>
        <div className="score-row">
          <Tooltip title="推荐最终分">
            <Progress percent={Math.min(100, Math.round(product.recommendScore * 100))} size="small" showInfo={false} />
          </Tooltip>
          <Text className="score-text">{product.recommendScore.toFixed(3)}</Text>
          <Popover trigger="click" placement="bottomRight" content={<ScoreExplanation product={product} />} title="推荐分数拆解">
            <Tooltip title="查看推荐解释">
              <Button type="text" size="small" icon={<InfoCircleOutlined />} aria-label="查看推荐解释" />
            </Tooltip>
          </Popover>
        </div>
        <div className="reason">{product.reason}</div>
        {!!product.policyHits?.length && (
          <Space wrap size={[4, 4]}>{product.policyHits.map((item) => <Tag color="gold" key={item}>{item}</Tag>)}</Space>
        )}
        <Space wrap size={[4, 4]}>
          {Array.from(new Set(product.tags || [])).slice(0, 4).map((tag) => (
            <Tag key={tag}>{tag}</Tag>
          ))}
        </Space>
        <Flex gap={8} className="product-actions">
          {actionButton('click', '点击')}
          {actionButton('collect', '收藏')}
          {actionButton('purchase', '购买', true)}
        </Flex>
      </div>
    </div>
  );
}

function ScoreExplanation({ product }: { product: Product }) {
  const entries = Object.entries(product.scoreBreakdown || {});
  return (
    <div className="score-explain">
      {entries.length ? entries.map(([label, value]) => (
        <Flex key={label} justify="space-between" gap={24}>
          <Text type="secondary">{label}</Text>
          <Text strong>{value.toFixed(4)}</Text>
        </Flex>
      )) : <Text type="secondary">该召回策略未经过融合精排</Text>}
      <Divider />
      <Flex justify="space-between" gap={24}><Text>最终推荐分</Text><Text strong>{product.recommendScore.toFixed(4)}</Text></Flex>
    </div>
  );
}

function PipelinePanel({ recommendation }: { recommendation?: RecommendResult }) {
  const stages = recommendation?.pipeline || [];
  return (
    <Card className="panel-card" title={<CardTitle icon={<NodeIndexOutlined />} title="排序服务链路" />}>
      <Alert
        type="info"
        showIcon
        message={recommendation?.experimentId || 'experiment routing'}
        description={recommendation?.modelVersion || 'ranker model'}
        className="compact-alert"
      />
      {stages.length ? (
        <Timeline
          className="pipeline"
          items={stages.map((stage) => ({
            color: 'blue',
            children: <PipelineStageItem stage={stage} />
          }))}
        />
      ) : (
        <Empty className="panel-empty" image={Empty.PRESENTED_IMAGE_SIMPLE} description="运行一次推荐后展示完整排序链路" />
      )}
    </Card>
  );
}

function PipelineStageItem({ stage }: { stage: PipelineStage }) {
  return (
    <div className="stage-item">
      <Flex justify="space-between">
        <Text strong>{stage.order}. {stage.name}</Text>
        <Tag>{stage.costMs}ms</Tag>
      </Flex>
      <Text type="secondary">{stage.engine}</Text>
      <div className="muted-line">{stage.detail}</div>
      <div className="stage-size">{`${stage.inputSize} -> ${stage.outputSize}`}</div>
    </div>
  );
}

function RecallPanel({ channels }: { channels: RecallChannel[] }) {
  return (
    <Card className="panel-card" title={<CardTitle icon={<BranchesOutlined />} title="多路召回" />}>
      <Space direction="vertical" size={14} className="full-width">
        {channels.length ? channels.map((channel) => (
          <div key={channel.code} className="recall-row">
            <Flex justify="space-between">
              <Text strong>{channel.name}</Text>
              <Text type="secondary">{channel.source}</Text>
            </Flex>
            <Progress percent={Math.round(channel.weight * 100)} size="small" />
            <Flex justify="space-between">
              <Tag color="blue">{channel.size} candidates</Tag>
              <Tag color="success">{channel.status}</Tag>
            </Flex>
          </div>
        )) : (
          <Empty className="panel-empty" image={Empty.PRESENTED_IMAGE_SIMPLE} description="暂无召回通道数据" />
        )}
      </Space>
    </Card>
  );
}

function ExperimentPanel({ experiments }: { experiments: Experiment[] }) {
  const columns: ColumnsType<Experiment> = [
    { title: '实验', dataIndex: 'name', key: 'name' },
    { title: '流量', dataIndex: 'traffic', key: 'traffic', width: 72 },
    { title: 'CTR', dataIndex: 'ctr', key: 'ctr', width: 72, render: (value: number) => `${(value * 100).toFixed(1)}%` },
    { title: 'CVR', dataIndex: 'cvr', key: 'cvr', width: 72, render: (value: number) => `${(value * 100).toFixed(1)}%` }
  ];
  return (
    <Card className="panel-card" title={<CardTitle icon={<ExperimentOutlined />} title="实验看板" />}>
      <Table size="small" rowKey="id" pagination={false} columns={columns} dataSource={experiments} />
    </Card>
  );
}

function ProfilePanel({ recommendation }: { recommendation?: RecommendResult }) {
  const profile = recommendation?.userProfile || {};
  const styleScores = (profile.styleScores || {}) as Record<string, number>;
  const entries = Object.entries(styleScores)
    .sort((a, b) => b[1] - a[1])
    .slice(0, 6);
  return (
    <Card className="panel-card" title={<CardTitle icon={<DatabaseOutlined />} title="用户画像与特征" />}>
      <Space direction="vertical" className="full-width" size={12}>
        <Flex justify="space-between">
          <Text type="secondary">Segment</Text>
          <Tag color="purple">{String(profile.segment || 'explorer')}</Tag>
        </Flex>
        <Flex justify="space-between">
          <Text type="secondary">Top Style</Text>
          <Text strong>{String(profile.topStyle || '-')}</Text>
        </Flex>
        <Flex justify="space-between">
          <Text type="secondary">Top Color</Text>
          <Text strong>{String(profile.topColor || '-')}</Text>
        </Flex>
        {entries.map(([key, value]) => (
          <div key={key}>
            <Flex justify="space-between">
              <Text>{key}</Text>
              <Text type="secondary">{value.toFixed(1)}</Text>
            </Flex>
            <Progress percent={Math.min(100, Math.round(value * 10))} size="small" showInfo={false} />
          </div>
        ))}
      </Space>
    </Card>
  );
}

function ArchitecturePanel({ layers, adapters }: { layers: EngineLayer[]; adapters: AdapterStatus[] }) {
  return (
    <Card className="panel-card" title={<CardTitle icon={<ApartmentOutlined />} title="架构运行状态" />}>
      <div className="layer-list">
        {layers.map((layer) => (
          <div className="layer-item" key={layer.name}>
            <Flex justify="space-between" align="center">
              <Text strong>{layer.name}</Text>
              <Tag color={layer.status === 'online' ? 'success' : 'processing'}>{layer.status}</Tag>
            </Flex>
            <Text type="secondary">{layer.description}</Text>
            <div className="component-tags">
              {layer.components.map((component) => (
                <Tag key={component}>{component}</Tag>
              ))}
            </div>
          </div>
        ))}
      </div>
      <Divider />
      <div className="adapter-grid">
        {adapters.map((adapter) => (
          <div key={adapter.name} className="adapter-chip">
            <Badge status={adapter.healthy ? 'success' : 'default'} />
            <span>{adapter.name}</span>
            <Text type="secondary">{adapter.mode}</Text>
          </div>
        ))}
      </div>
    </Card>
  );
}

function DistributionPanel({ dashboard }: { dashboard?: Dashboard }) {
  const trend = dashboard?.eventTrend || [];
  const maxTrendCount = Math.max(1, ...trend.map((point) => point.count));
  const trendTotal = trend.reduce((sum, point) => sum + point.count, 0);
  return (
    <Card className="panel-card" title={<CardTitle icon={<BarChartOutlined />} title="业务分布" />}>
      <Space direction="vertical" size={14} className="full-width">
        {trend.length > 0 && (
          <div className="event-trend-block">
            <Flex justify="space-between" align="baseline">
              <Text strong>近30分钟事件趋势</Text>
              <Text type="secondary">共 {trendTotal.toLocaleString()} 次</Text>
            </Flex>
            <div className="event-trend" role="img" aria-label={`近30分钟共 ${trendTotal} 次事件`}>
              {trend.map((point) => (
                <Tooltip key={point.timestamp} title={`${formatClock(point.timestamp)} · ${point.count} 次`}>
                  <span className="event-trend-bar-wrap">
                    <span
                      className="event-trend-bar"
                      style={{ height: `${Math.max(4, Math.round((point.count / maxTrendCount) * 100))}%` }}
                    />
                  </span>
                </Tooltip>
              ))}
            </div>
            <Flex justify="space-between">
              <Text type="secondary" className="trend-time">{formatClock(trend[0]?.timestamp)}</Text>
              <Text type="secondary" className="trend-time">{formatClock(trend[trend.length - 1]?.timestamp)}</Text>
            </Flex>
            <Divider />
          </div>
        )}
        {(dashboard?.categoryStats || []).slice(0, 6).map((category) => (
          <div key={category.categoryId}>
            <Flex justify="space-between">
              <Text>{category.categoryName}</Text>
              <Text type="secondary">{category.eventCount.toLocaleString()}</Text>
            </Flex>
            <Progress percent={Math.min(100, Math.round(category.conversionRate * 600))} size="small" showInfo={false} />
          </div>
        ))}
        <Divider />
        {(dashboard?.actionDistribution || []).map((action) => (
          <Flex key={action.action} justify="space-between" align="center">
            <Text>{action.label}</Text>
            <Space>
              <div className="mini-bar">
                <span style={{ width: `${Math.round(action.percentage * 100)}%` }} />
              </div>
              <Text type="secondary">{Math.round(action.percentage * 100)}%</Text>
            </Space>
          </Flex>
        ))}
      </Space>
    </Card>
  );
}

function RecentEventsPanel({ events }: { events: BehaviorEvent[] }) {
  return (
    <Card className="panel-card" title={<CardTitle icon={<ApiOutlined />} title="实时事件" />}>
      <List
        className="event-list"
        dataSource={events.slice(0, 8)}
        rowKey={(event) => event.eventId || `${event.userId}-${event.productId}-${event.action}-${event.timestamp}`}
        locale={{
          emptyText: <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="暂无实时事件，先在调度台写入一次行为" />
        }}
        renderItem={(event) => {
          const meta = actionMeta[event.action] || { label: event.action, color: 'default' };
          return (
            <List.Item>
              <List.Item.Meta
                avatar={<div className={`event-dot action-${event.action}`} />}
                title={(
                  <Flex justify="space-between" align="center" gap={8} className="event-title">
                    <Space size={6} className="event-product">
                      <Tag color={meta.color}>{meta.label}</Tag>
                      <Text ellipsis>{event.productName || `商品 ${event.productId}`}</Text>
                    </Space>
                    <Tooltip title={new Date(event.timestamp).toLocaleString('zh-CN', { hour12: false })}>
                      <Text type="secondary" className="event-time">{formatClock(event.timestamp)}</Text>
                    </Tooltip>
                  </Flex>
                )}
                description={`${event.userId} / ${event.scene}`}
              />
            </List.Item>
          );
        }}
      />
    </Card>
  );
}

function formatClock(timestamp?: number) {
  if (!timestamp) {
    return '--:--:--';
  }
  return new Date(timestamp).toLocaleTimeString('zh-CN', { hour12: false });
}

function CardTitle({ icon, title }: { icon: React.ReactNode; title: string }) {
  return (
    <Space>
      {icon}
      <span>{title}</span>
    </Space>
  );
}

export default App;
