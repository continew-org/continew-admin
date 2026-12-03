-- liquibase formatted sql

-- changeset charles7c:1
-- comment 创建订单主表
CREATE TABLE IF NOT EXISTS `biz_order` (
    `id`            bigint        AUTO_INCREMENT      COMMENT 'ID',
    `order_no`      varchar(32)   NOT NULL            COMMENT '订单号',
    `customer_name` varchar(64)   NOT NULL            COMMENT '客户名称',
    `order_time`    datetime      NOT NULL            COMMENT '下单时间',
    `amount`        decimal(12,2) NOT NULL DEFAULT 0  COMMENT '订单金额',
    `status`        tinyint       NOT NULL DEFAULT 1  COMMENT '状态（1：启用；2：禁用）',
    `create_user`   bigint        NOT NULL            COMMENT '创建人',
    `create_time`   datetime      NOT NULL            COMMENT '创建时间',
    `update_user`   bigint        DEFAULT NULL        COMMENT '修改人',
    `update_time`   datetime      DEFAULT NULL        COMMENT '修改时间',
    `tenant_id`     bigint        NOT NULL DEFAULT 0  COMMENT '租户ID',
    `deleted`       bigint        NOT NULL DEFAULT 0  COMMENT '是否已删除（0：否；id：是）',
    PRIMARY KEY (`id`),
    UNIQUE INDEX `uk_order_no`(`order_no`, `deleted`, `tenant_id`),
    INDEX `idx_create_user`(`create_user`),
    INDEX `idx_update_user`(`update_user`),
    INDEX `idx_tenant_id`(`tenant_id`),
    INDEX `idx_deleted`(`deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='订单表';

-- changeset charles7c:2
-- comment 创建订单明细表
CREATE TABLE IF NOT EXISTS `biz_order_item` (
    `id`           bigint        AUTO_INCREMENT      COMMENT 'ID',
    `order_id`     bigint        NOT NULL            COMMENT '订单 ID',
    `product_name` varchar(128)  NOT NULL            COMMENT '商品名称',
    `quantity`     int           NOT NULL DEFAULT 1  COMMENT '数量',
    `price`        decimal(12,2) NOT NULL DEFAULT 0  COMMENT '单价',
    `sort`         int           NOT NULL DEFAULT 999 COMMENT '排序',
    `create_user`  bigint        NOT NULL            COMMENT '创建人',
    `create_time`  datetime      NOT NULL            COMMENT '创建时间',
    `update_user`  bigint        DEFAULT NULL        COMMENT '修改人',
    `update_time`  datetime      DEFAULT NULL        COMMENT '修改时间',
    `tenant_id`    bigint        NOT NULL DEFAULT 0  COMMENT '租户ID',
    `deleted`      bigint        NOT NULL DEFAULT 0  COMMENT '是否已删除（0：否；id：是）',
    PRIMARY KEY (`id`),
    INDEX `idx_order_id`(`order_id`),
    INDEX `idx_create_user`(`create_user`),
    INDEX `idx_update_user`(`update_user`),
    INDEX `idx_tenant_id`(`tenant_id`),
    INDEX `idx_deleted`(`deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='订单明细表';
