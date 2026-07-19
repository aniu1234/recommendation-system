import { useState } from 'react';
import { Layout, Menu, theme as antdTheme } from 'antd';
import {
  DashboardOutlined,
  ThunderboltOutlined,
  ShoppingOutlined,
  UserOutlined,
  CloudServerOutlined,
  RocketOutlined,
} from '@ant-design/icons';
import { Outlet, useLocation, useNavigate } from 'react-router-dom';

const { Header, Sider, Content } = Layout;

const menuItems = [
  { key: '/dashboard', icon: <DashboardOutlined />, label: '数据大屏' },
  { key: '/recommend', icon: <ThunderboltOutlined />, label: '推荐引擎' },
  { key: '/products', icon: <ShoppingOutlined />, label: '商品管理' },
  { key: '/profile', icon: <UserOutlined />, label: '用户画像' },
  { key: '/system', icon: <CloudServerOutlined />, label: '系统监控' },
];

export default function BasicLayout() {
  const [collapsed, setCollapsed] = useState(false);
  const location = useLocation();
  const navigate = useNavigate();
  const { token } = antdTheme.useToken();

  return (
    <Layout style={{ minHeight: '100vh' }}>
      <Sider
        trigger={null}
        collapsible
        collapsed={collapsed}
        theme="light"
        style={{
          borderRight: `1px solid ${token.colorBorderSecondary}`,
        }}
      >
        <div
          style={{
            height: 64,
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            gap: 8,
            borderBottom: `1px solid ${token.colorBorderSecondary}`,
          }}
        >
          <RocketOutlined style={{ fontSize: 24, color: token.colorPrimary }} />
          {!collapsed && (
            <span style={{ fontSize: 16, fontWeight: 700, color: token.colorText }}>
              RecSys v2.0
            </span>
          )}
        </div>
        <Menu
          mode="inline"
          selectedKeys={[location.pathname]}
          items={menuItems}
          onClick={({ key }) => navigate(key)}
          style={{ borderRight: 'none' }}
        />
      </Sider>
      <Layout>
        <Header
          style={{
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            borderBottom: `1px solid ${token.colorBorderSecondary}`,
          }}
        >
          <span style={{ fontSize: 18, fontWeight: 600 }}>
            实时推荐引擎系统
          </span>
          <span style={{ color: token.colorTextSecondary, fontSize: 13 }}>
            Flink 2.0 + Kafka + HBase + Elasticsearch + Redis
          </span>
        </Header>
        <Content
          style={{
            margin: 16,
            padding: 24,
            background: token.colorBgContainer,
            borderRadius: token.borderRadius,
            minHeight: 280,
            overflow: 'auto',
          }}
        >
          <Outlet />
        </Content>
      </Layout>
    </Layout>
  );
}
