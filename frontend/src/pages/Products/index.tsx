import { useState, useEffect } from 'react';
import {
  Card,
  Table,
  Input,
  Select,
  Space,
  Button,
  Tag,
  Typography,
  Image,
  Statistic,
  Row,
  Col,
} from 'antd';
import {
  SearchOutlined,
  ShoppingOutlined,
  FireOutlined,
  ReloadOutlined,
} from '@ant-design/icons';
import type { ProductList } from '../../types';
import { getProducts } from '../../api';

const { Text } = Typography;

const categoryOptions = [
  { value: 1, label: 'Electronics' },
  { value: 2, label: 'Clothing' },
  { value: 3, label: 'Home' },
  { value: 4, label: 'Books' },
  { value: 5, label: 'Sports' },
  { value: 6, label: 'Beauty' },
];

const sortOptions = [
  { value: 'hot', label: '按热度' },
  { value: 'price_asc', label: '价格升序' },
  { value: 'price_desc', label: '价格降序' },
];

export default function Products() {
  const [data, setData] = useState<ProductList | null>(null);
  const [loading, setLoading] = useState(true);
  const [page, setPage] = useState(1);
  const [categoryId, setCategoryId] = useState<number | undefined>();
  const [sortBy, setSortBy] = useState<string>('hot');
  const [keyword, setKeyword] = useState('');

  const fetchData = async () => {
    setLoading(true);
    try {
      const result = await getProducts(page, 20, categoryId, sortBy);
      setData(result);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchData();
  }, [page, categoryId, sortBy]);

  const columns = [
    {
      title: '商品ID',
      dataIndex: 'productId',
      key: 'id',
      width: 80,
    },
    {
      title: '商品图片',
      dataIndex: 'imageUrl',
      key: 'image',
      width: 80,
      render: (url: string) => (
        <Image
          src={url}
          width={50}
          height={50}
          style={{ borderRadius: 6, objectFit: 'cover' }}
          fallback="data:image/svg+xml;base64,PHN2ZyB3aWR0aD0iNTAiIGhlaWdodD0iNTAiIHhtbG5zPSJodHRwOi8vd3d3LnczLm9yZy8yMDAwL3N2ZyI+PHJlY3Qgd2lkdGg9IjUwIiBoZWlnaHQ9IjUwIiBmaWxsPSIjZjBmMGYwIi8+PC9zdmc+"
        />
      ),
    },
    {
      title: '商品名称',
      dataIndex: 'productName',
      key: 'name',
      ellipsis: true,
    },
    {
      title: '类目',
      dataIndex: 'categoryName',
      key: 'category',
      width: 120,
      render: (name: string) => <Tag color="blue">{name}</Tag>,
    },
    {
      title: '颜色',
      dataIndex: 'color',
      key: 'color',
      width: 80,
      render: (color: string) => {
        const colors: Record<string, string> = {
          red: '#f5222d', blue: '#1677ff', black: '#000', white: '#d9d9d9',
          green: '#52c41a', gold: '#faad14',
        };
        return (
          <Space>
            <div style={{ width: 14, height: 14, borderRadius: 3, background: colors[color] || '#ccc', border: '1px solid #ddd' }} />
            <Text style={{ fontSize: 12 }}>{color}</Text>
          </Space>
        );
      },
    },
    {
      title: '产地',
      dataIndex: 'origin',
      key: 'origin',
      width: 80,
    },
    {
      title: '风格',
      dataIndex: 'style',
      key: 'style',
      width: 100,
      render: (style: string) => <Tag>{style}</Tag>,
    },
    {
      title: '价格',
      dataIndex: 'price',
      key: 'price',
      width: 100,
      sorter: (a: any, b: any) => a.price - b.price,
      render: (price: number) => <Text strong style={{ color: '#fa541c' }}>¥{price.toFixed(2)}</Text>,
    },
    {
      title: '热度',
      dataIndex: 'hotScore',
      key: 'hot',
      width: 100,
      sorter: (a: any, b: any) => a.hotScore - b.hotScore,
      render: (score: number) => (
        <Space>
          <FireOutlined style={{ color: '#fa541c' }} />
          <Text>{score.toFixed(0)}</Text>
        </Space>
      ),
    },
    {
      title: '点击',
      dataIndex: 'clickCount',
      key: 'clicks',
      width: 80,
      render: (v: number) => v.toLocaleString(),
    },
    {
      title: '购买',
      dataIndex: 'purchaseCount',
      key: 'purchases',
      width: 80,
      render: (v: number) => <Text strong>{v.toLocaleString()}</Text>,
    },
  ];

  return (
    <div>
      {/* Stats Row */}
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={6}>
          <Card size="small">
            <Statistic title="商品总数" value={data?.total || 0} prefix={<ShoppingOutlined />} />
          </Card>
        </Col>
        <Col span={6}>
          <Card size="small">
            <Statistic
              title="当前页"
              value={data?.page || 1}
              suffix={`/ ${data?.totalPages || 1}`}
            />
          </Card>
        </Col>
        <Col span={6}>
          <Card size="small">
            <Statistic
              title="最高热度"
              value={data?.products[0]?.hotScore?.toFixed(0) || 0}
              prefix={<FireOutlined style={{ color: '#fa541c' }} />}
            />
          </Card>
        </Col>
        <Col span={6}>
          <Card size="small">
            <Statistic
              title="平均价格"
              value={
                data?.products.length
                  ? (data.products.reduce((s, p) => s + p.price, 0) / data.products.length).toFixed(2)
                  : '0.00'
              }
              prefix="¥"
            />
          </Card>
        </Col>
      </Row>

      <Card>
        {/* Filter Bar */}
        <Space style={{ marginBottom: 16 }} wrap>
          <Input
            placeholder="搜索商品名称..."
            prefix={<SearchOutlined />}
            value={keyword}
            onChange={(e) => setKeyword(e.target.value)}
            style={{ width: 250 }}
            onPressEnter={fetchData}
          />
          <Select
            placeholder="选择类目"
            allowClear
            value={categoryId}
            onChange={(v) => { setCategoryId(v); setPage(1); }}
            options={categoryOptions}
            style={{ width: 150 }}
          />
          <Select
            value={sortBy}
            onChange={setSortBy}
            options={sortOptions}
            style={{ width: 130 }}
          />
          <Button icon={<ReloadOutlined />} onClick={fetchData}>
            刷新
          </Button>
        </Space>

        <Table
          dataSource={data?.products || []}
          columns={columns}
          rowKey="productId"
          loading={loading}
          size="middle"
          pagination={{
            current: data?.page || 1,
            total: data?.total || 0,
            pageSize: 20,
            showSizeChanger: false,
            showTotal: (total) => `共 ${total} 条`,
            onChange: (p) => setPage(p),
          }}
          scroll={{ x: 1000 }}
        />
      </Card>
    </div>
  );
}
