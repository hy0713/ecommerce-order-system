USE ecommerce;
SET NAMES utf8mb4;

-- 结算请求去重：请求占位和订单结果与本地订单事务一起提交。
CREATE TABLE IF NOT EXISTS checkout_request (
  user_id BIGINT NOT NULL,
  request_id VARCHAR(64) NOT NULL,
  request_hash VARCHAR(64) NOT NULL,
  order_id BIGINT DEFAULT NULL,
  PRIMARY KEY (user_id, request_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 商品服务业务幂等：与扣减/回补处于同一事务。
CREATE TABLE IF NOT EXISTS stock_operation (
  operation_id VARCHAR(100) NOT NULL,
  product_id BIGINT NOT NULL,
  quantity INT NOT NULL,
  operation_type VARCHAR(16) NOT NULL,
  product_name VARCHAR(128) DEFAULT NULL,
  price DECIMAL(10,2) DEFAULT NULL,
  PRIMARY KEY (operation_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
