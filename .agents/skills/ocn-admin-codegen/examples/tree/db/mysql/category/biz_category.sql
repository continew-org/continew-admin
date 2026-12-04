-- liquibase formatted sql

-- changeset charles7c:1
-- comment 创建分类表
CREATE TABLE IF NOT EXISTS `biz_category` (
    `id`          bigint       AUTO_INCREMENT      COMMENT 'ID',
    `parent_id`   bigint       NOT NULL DEFAULT 0  COMMENT '上级ID（0：根节点）',
    `name`        varchar(64)  NOT NULL            COMMENT '名称',
    `sort`        int          NOT NULL DEFAULT 999 COMMENT '排序',
    `status`      tinyint      NOT NULL DEFAULT 1  COMMENT '状态（1：启用；2：禁用）',
    `description` varchar(200) DEFAULT NULL        COMMENT '描述',
    `cover_url`   varchar(512) DEFAULT NULL        COMMENT '封面图片 URL',
    `create_user` bigint       NOT NULL            COMMENT '创建人',
    `create_time` datetime     NOT NULL            COMMENT '创建时间',
    `update_user` bigint       DEFAULT NULL        COMMENT '修改人',
    `update_time` datetime     DEFAULT NULL        COMMENT '修改时间',
    `tenant_id`   bigint       NOT NULL DEFAULT 0  COMMENT '租户ID',
    `deleted`     bigint       NOT NULL DEFAULT 0  COMMENT '是否已删除（0：否；id：是）',
    PRIMARY KEY (`id`),
    UNIQUE INDEX `uk_category_name`(`name`, `parent_id`, `deleted`, `tenant_id`),
    INDEX `idx_parent_id`(`parent_id`),
    INDEX `idx_create_user`(`create_user`),
    INDEX `idx_update_user`(`update_user`),
    INDEX `idx_tenant_id`(`tenant_id`),
    INDEX `idx_deleted`(`deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='分类表';
