-- liquibase formatted sql

-- changeset charles7c:1
-- comment 初始化表结构
CREATE TABLE IF NOT EXISTS `sys_menu` (
    `id`          bigint       AUTO_INCREMENT              COMMENT 'ID',
    `title`       varchar(30)  NOT NULL                    COMMENT '标题',
    `parent_id`   bigint       NOT NULL DEFAULT 0          COMMENT '上级菜单ID',
    `type`        tinyint      UNSIGNED NOT NULL DEFAULT 1 COMMENT '类型（1：目录；2：菜单；3：按钮）',
    `path`        varchar(255) DEFAULT NULL                COMMENT '路由地址',
    `name`        varchar(50)  DEFAULT NULL                COMMENT '组件名称',
    `component`   varchar(255) DEFAULT NULL                COMMENT '组件路径',
    `redirect`    varchar(255) DEFAULT NULL                COMMENT '重定向地址',
    `icon`        varchar(50)  DEFAULT NULL                COMMENT '图标',
    `is_external` bit(1)       DEFAULT b'0'                COMMENT '是否外链',
    `is_cache`    bit(1)       DEFAULT b'0'                COMMENT '是否缓存',
    `is_hidden`   bit(1)       DEFAULT b'0'                COMMENT '是否隐藏',
    `permission`  varchar(100) DEFAULT NULL                COMMENT '权限标识',
    `sort`        int          NOT NULL DEFAULT 999        COMMENT '排序',
    `status`      tinyint      UNSIGNED NOT NULL DEFAULT 1 COMMENT '状态（1：启用；2：禁用）',
    `create_user` bigint       NOT NULL                    COMMENT '创建人',
    `create_time` datetime     NOT NULL                    COMMENT '创建时间',
    `update_user` bigint       DEFAULT NULL                COMMENT '修改人',
    `update_time` datetime     DEFAULT NULL                COMMENT '修改时间',
    `deleted`     bigint       NOT NULL DEFAULT 0          COMMENT '是否已删除（0：否；id：是）',
    PRIMARY KEY (`id`),
    UNIQUE INDEX `uk_title_parent_id`(`title`, `parent_id`, `deleted`),
    INDEX `idx_parent_id`(`parent_id`),
    INDEX `idx_create_user`(`create_user`),
    INDEX `idx_update_user`(`update_user`),
    INDEX `idx_deleted`(`deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='菜单表';

CREATE TABLE IF NOT EXISTS `sys_dept` (
    `id`          bigint       AUTO_INCREMENT              COMMENT 'ID',
    `name`        varchar(30)  NOT NULL                    COMMENT '名称',
    `parent_id`   bigint       NOT NULL DEFAULT 0          COMMENT '上级部门ID',
    `ancestors`   varchar(512) NOT NULL DEFAULT ''         COMMENT '祖级列表',
    `description` varchar(200) DEFAULT NULL                COMMENT '描述',
    `sort`        int          NOT NULL DEFAULT 999        COMMENT '排序',
    `status`      tinyint      UNSIGNED NOT NULL DEFAULT 1 COMMENT '状态（1：启用；2：禁用）',
    `is_system`   bit(1)       NOT NULL DEFAULT b'0'       COMMENT '是否为系统内置数据',
    `create_user` bigint       NOT NULL                    COMMENT '创建人',
    `create_time` datetime     NOT NULL                    COMMENT '创建时间',
    `update_user` bigint       DEFAULT NULL                COMMENT '修改人',
    `update_time` datetime     DEFAULT NULL                COMMENT '修改时间',
    `deleted`     bigint       NOT NULL DEFAULT 0          COMMENT '是否已删除（0：否；id：是）',
    PRIMARY KEY (`id`),
    UNIQUE INDEX `uk_name_parent_id`(`name`, `parent_id`, `deleted`),
    INDEX `idx_parent_id`(`parent_id`),
    INDEX `idx_create_user`(`create_user`),
    INDEX `idx_update_user`(`update_user`),
    INDEX `idx_deleted`(`deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='部门表';

CREATE TABLE IF NOT EXISTS `sys_role` (
    `id`                  bigint       AUTO_INCREMENT        COMMENT 'ID',
    `name`                varchar(30)  NOT NULL              COMMENT '名称',
    `code`                varchar(30)  NOT NULL              COMMENT '编码',
    `data_scope`          tinyint      NOT NULL DEFAULT 4    COMMENT '数据权限（1：全部数据权限；2：本部门及以下数据权限；3：本部门数据权限；4：仅本人数据权限；5：自定义数据权限）',
    `description`         varchar(200) DEFAULT NULL          COMMENT '描述',
    `sort`                int          NOT NULL DEFAULT 999  COMMENT '排序',
    `is_system`           bit(1)       NOT NULL DEFAULT b'0' COMMENT '是否为系统内置数据',
    `menu_check_strictly` bit(1)       DEFAULT b'1'          COMMENT '菜单选择是否父子节点关联',
    `dept_check_strictly` bit(1)       DEFAULT b'1'          COMMENT '部门选择是否父子节点关联',
    `create_user`         bigint       NOT NULL              COMMENT '创建人',
    `create_time`         datetime     NOT NULL              COMMENT '创建时间',
    `update_user`         bigint       DEFAULT NULL          COMMENT '修改人',
    `update_time`         datetime     DEFAULT NULL          COMMENT '修改时间',
    `deleted`             bigint       NOT NULL DEFAULT 0    COMMENT '是否已删除（0：否；id：是）',
    PRIMARY KEY (`id`),
    UNIQUE INDEX `uk_name`(`name`, `deleted`),
    UNIQUE INDEX `uk_code`(`code`, `deleted`),
    INDEX `idx_create_user`(`create_user`),
    INDEX `idx_update_user`(`update_user`),
    INDEX `idx_deleted`(`deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='角色表';

CREATE TABLE IF NOT EXISTS `sys_user` (
    `id`             bigint       AUTO_INCREMENT              COMMENT 'ID',
    `username`       varchar(64)  NOT NULL                    COMMENT '用户名',
    `nickname`       varchar(30)  NOT NULL                    COMMENT '昵称',
    `password`       varchar(255) DEFAULT NULL                COMMENT '密码',
    `gender`         tinyint      UNSIGNED NOT NULL DEFAULT 0 COMMENT '性别（0：未知；1：男；2：女）',
    `email`          varchar(255) DEFAULT NULL                COMMENT '邮箱',
    `phone`          varchar(255) DEFAULT NULL                COMMENT '手机号码',
    `avatar`         longtext     DEFAULT NULL                COMMENT '头像',
    `description`    varchar(200) DEFAULT NULL                COMMENT '描述',
    `status`         tinyint      UNSIGNED NOT NULL DEFAULT 1 COMMENT '状态（1：启用；2：禁用）',
    `is_system`      bit(1)       NOT NULL DEFAULT b'0'       COMMENT '是否为系统内置数据',
    `pwd_reset_time` datetime     DEFAULT NULL                COMMENT '最后一次修改密码时间',
    `dept_id`        bigint       NOT NULL                    COMMENT '部门ID',
    `create_user`    bigint       DEFAULT NULL                COMMENT '创建人',
    `create_time`    datetime     NOT NULL                    COMMENT '创建时间',
    `update_user`    bigint       DEFAULT NULL                COMMENT '修改人',
    `update_time`    datetime     DEFAULT NULL                COMMENT '修改时间',
    `deleted`        bigint       NOT NULL DEFAULT 0          COMMENT '是否已删除（0：否；id：是）',
    PRIMARY KEY (`id`),
    UNIQUE INDEX `uk_username`(`username`, `deleted`),
    UNIQUE INDEX `uk_email`(`email`, `deleted`),
    UNIQUE INDEX `uk_phone`(`phone`, `deleted`),
    INDEX `idx_dept_id`(`dept_id`),
    INDEX `idx_create_user`(`create_user`),
    INDEX `idx_update_user`(`update_user`),
    INDEX `idx_deleted`(`deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户表';

CREATE TABLE IF NOT EXISTS `sys_user_password_history` (
    `id`          bigint       AUTO_INCREMENT COMMENT 'ID',
    `user_id`     bigint       NOT NULL       COMMENT '用户ID',
    `password`    varchar(255) NOT NULL       COMMENT '密码',
    `create_time` datetime     NOT NULL       COMMENT '创建时间',
    PRIMARY KEY (`id`),
    INDEX `idx_user_id`(`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户历史密码表';

CREATE TABLE IF NOT EXISTS `sys_user_social` (
    `id`              bigint       AUTO_INCREMENT     COMMENT 'ID',
    `source`          varchar(255) NOT NULL           COMMENT '来源',
    `open_id`         varchar(255) NOT NULL           COMMENT '开放ID',
    `user_id`         bigint       NOT NULL           COMMENT '用户ID',
    `meta_json`       text         DEFAULT NULL       COMMENT '附加信息',
    `last_login_time` datetime     DEFAULT NULL       COMMENT '最后登录时间',
    `create_time`     datetime     NOT NULL           COMMENT '创建时间',
    `update_time`     datetime     DEFAULT NULL       COMMENT '修改时间',
    `deleted`         bigint       NOT NULL DEFAULT 0 COMMENT '是否已删除（0：否；id：是）',
    PRIMARY KEY (`id`),
    UNIQUE INDEX `uk_source_open_id`(`source`, `open_id`, `deleted`),
    INDEX `idx_deleted`(`deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户社会化关联表';

CREATE TABLE IF NOT EXISTS `sys_user_role` (
    `id`      bigint AUTO_INCREMENT COMMENT 'ID',
    `user_id` bigint NOT NULL       COMMENT '用户ID',
    `role_id` bigint NOT NULL       COMMENT '角色ID',
    PRIMARY KEY (`id`),
    UNIQUE INDEX `uk_user_id_role_id`(`user_id`, `role_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户和角色关联表';

CREATE TABLE IF NOT EXISTS `sys_role_menu` (
    `role_id` bigint NOT NULL COMMENT '角色ID',
    `menu_id` bigint NOT NULL COMMENT '菜单ID',
    PRIMARY KEY (`role_id`, `menu_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='角色和菜单关联表';

CREATE TABLE IF NOT EXISTS `sys_role_dept` (
    `role_id` bigint NOT NULL COMMENT '角色ID',
    `dept_id` bigint NOT NULL COMMENT '部门ID',
    PRIMARY KEY (`role_id`, `dept_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='角色和部门关联表';

CREATE TABLE IF NOT EXISTS `sys_option` (
    `id`            bigint       AUTO_INCREMENT COMMENT 'ID',
    `category`      varchar(50)  NOT NULL       COMMENT '类别',
    `name`          varchar(50)  NOT NULL       COMMENT '名称',
    `code`          varchar(100) NOT NULL       COMMENT '键',
    `value`         longtext     DEFAULT NULL   COMMENT '值',
    `default_value` longtext     DEFAULT NULL   COMMENT '默认值',
    `description`   varchar(200) DEFAULT NULL   COMMENT '描述',
    `update_user`   bigint       DEFAULT NULL   COMMENT '修改人',
    `update_time`   datetime     DEFAULT NULL   COMMENT '修改时间',
    PRIMARY KEY (`id`),
    UNIQUE INDEX `uk_category_code`(`category`, `code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='参数表';

CREATE TABLE IF NOT EXISTS `sys_dict` (
    `id`          bigint       AUTO_INCREMENT        COMMENT 'ID',
    `name`        varchar(30)  NOT NULL              COMMENT '名称',
    `code`        varchar(30)  NOT NULL              COMMENT '编码',
    `description` varchar(200) DEFAULT NULL          COMMENT '描述',
    `is_system`   bit(1)       NOT NULL DEFAULT b'0' COMMENT '是否为系统内置数据',
    `create_user` bigint       NOT NULL              COMMENT '创建人',
    `create_time` datetime     NOT NULL              COMMENT '创建时间',
    `update_user` bigint       DEFAULT NULL          COMMENT '修改人',
    `update_time` datetime     DEFAULT NULL          COMMENT '修改时间',
    `deleted`     bigint       NOT NULL DEFAULT 0    COMMENT '是否已删除（0：否；id：是）',
    PRIMARY KEY (`id`),
    UNIQUE INDEX `uk_name`(`name`, `deleted`),
    UNIQUE INDEX `uk_code`(`code`, `deleted`),
    INDEX `idx_deleted`(`deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='字典表';

CREATE TABLE IF NOT EXISTS `sys_dict_item` (
    `id`          bigint       AUTO_INCREMENT              COMMENT 'ID',
    `label`       varchar(30)  NOT NULL                    COMMENT '标签',
    `value`       varchar(30)  NOT NULL                    COMMENT '值',
    `color`       varchar(30)  DEFAULT NULL                COMMENT '标签颜色',
    `sort`        int          NOT NULL DEFAULT 999        COMMENT '排序',
    `description` varchar(200) DEFAULT NULL                COMMENT '描述',
    `status`      tinyint      UNSIGNED NOT NULL DEFAULT 1 COMMENT '状态（1：启用；2：禁用）',
    `dict_id`     bigint       NOT NULL                    COMMENT '字典ID',
    `create_user` bigint       NOT NULL                    COMMENT '创建人',
    `create_time` datetime     NOT NULL                    COMMENT '创建时间',
    `update_user` bigint       DEFAULT NULL                COMMENT '修改人',
    `update_time` datetime     DEFAULT NULL                COMMENT '修改时间',
    `deleted`     bigint       NOT NULL DEFAULT 0          COMMENT '是否已删除（0：否；id：是）',
    PRIMARY KEY (`id`),
    UNIQUE INDEX `uk_value_dict_id`(`value`, `dict_id`, `deleted`),
    INDEX `idx_dict_id`(`dict_id`),
    INDEX `idx_create_user`(`create_user`),
    INDEX `idx_update_user`(`update_user`),
    INDEX `idx_deleted`(`deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='字典项表';

CREATE TABLE IF NOT EXISTS `sys_log` (
    `id`               bigint       AUTO_INCREMENT              COMMENT 'ID',
    `trace_id`         varchar(255) DEFAULT NULL                COMMENT '链路ID',
    `description`      varchar(255) NOT NULL                    COMMENT '日志描述',
    `module`           varchar(100) NOT NULL                    COMMENT '所属模块',
    `request_url`      varchar(512) NOT NULL                    COMMENT '请求URL',
    `request_method`   varchar(10)  NOT NULL                    COMMENT '请求方式',
    `request_headers`  text         DEFAULT NULL                COMMENT '请求头',
    `request_body`     text         DEFAULT NULL                COMMENT '请求体',
    `status_code`      int          NOT NULL                    COMMENT '状态码',
    `response_headers` text         DEFAULT NULL                COMMENT '响应头',
    `response_body`    mediumtext   DEFAULT NULL                COMMENT '响应体',
    `time_taken`       bigint       NOT NULL                    COMMENT '耗时（ms）',
    `ip`               varchar(100) DEFAULT NULL                COMMENT 'IP',
    `address`          varchar(255) DEFAULT NULL                COMMENT 'IP归属地',
    `browser`          varchar(100) DEFAULT NULL                COMMENT '浏览器',
    `os`               varchar(100) DEFAULT NULL                COMMENT '操作系统',
    `status`           tinyint      UNSIGNED NOT NULL DEFAULT 1 COMMENT '状态（1：成功；2：失败）',
    `error_msg`        text         DEFAULT NULL                COMMENT '错误信息',
    `create_user`      bigint       DEFAULT NULL                COMMENT '创建人',
    `create_time`      datetime     NOT NULL                    COMMENT '创建时间',
    PRIMARY KEY (`id`),
    INDEX `idx_module`(`module`),
    INDEX `idx_ip`(`ip`),
    INDEX `idx_address`(`address`),
    INDEX `idx_create_time`(`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统日志表';

CREATE TABLE IF NOT EXISTS `sys_message` (
    `id`          bigint       AUTO_INCREMENT              COMMENT 'ID',
    `title`       varchar(50)  NOT NULL                    COMMENT '标题',
    `content`     text         DEFAULT NULL                COMMENT '内容',
    `type`        tinyint      UNSIGNED NOT NULL DEFAULT 1 COMMENT '类型（1：系统消息；2：安全消息）',
    `path`        varchar(255) DEFAULT NULL                COMMENT '跳转路径',
    `scope`       tinyint      UNSIGNED NOT NULL DEFAULT 1 COMMENT '通知范围（1：所有人；2：指定用户）',
    `users`       json         DEFAULT NULL                COMMENT '通知用户',
    `create_time` datetime     NOT NULL                    COMMENT '创建时间',
    `update_time` datetime     DEFAULT NULL                COMMENT '修改时间',
    `deleted`     bigint       NOT NULL DEFAULT 0          COMMENT '是否已删除（0：否；id：是）',
    PRIMARY KEY (`id`),
    INDEX `idx_deleted`(`deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='消息表';

CREATE TABLE IF NOT EXISTS `sys_message_log` (
    `message_id` bigint   NOT NULL     COMMENT '消息ID',
    `user_id`    bigint   NOT NULL     COMMENT '用户ID',
    `read_time`  datetime DEFAULT NULL COMMENT '读取时间',
    PRIMARY KEY (`message_id`, `user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='消息日志表';

CREATE TABLE IF NOT EXISTS `sys_notice` (
    `id`             bigint       AUTO_INCREMENT              COMMENT 'ID',
    `title`          varchar(150) NOT NULL                    COMMENT '标题',
    `content`        mediumtext   NOT NULL                    COMMENT '内容',
    `type`           varchar(30)  NOT NULL                    COMMENT '分类',
    `notice_scope`   tinyint      UNSIGNED NOT NULL DEFAULT 1 COMMENT '通知范围（1：所有人；2：指定用户）',
    `notice_users`   json         DEFAULT NULL                COMMENT '通知用户',
    `notice_methods` json         DEFAULT NULL                COMMENT '通知方式（1：系统消息；2：登录弹窗）',
    `is_timing`      bit(1)       NOT NULL DEFAULT b'0'       COMMENT '是否定时',
    `publish_time`   datetime     DEFAULT NULL                COMMENT '发布时间',
    `is_top`         bit(1)       NOT NULL DEFAULT b'0'       COMMENT '是否置顶',
    `status`         tinyint      UNSIGNED NOT NULL DEFAULT 1 COMMENT '状态（1：草稿；2：待发布；3：已发布）',
    `create_user`    bigint       NOT NULL                    COMMENT '创建人',
    `create_time`    datetime     NOT NULL                    COMMENT '创建时间',
    `update_user`    bigint       DEFAULT NULL                COMMENT '修改人',
    `update_time`    datetime     DEFAULT NULL                COMMENT '修改时间',
    `deleted`        bigint       NOT NULL DEFAULT 0          COMMENT '是否已删除（0：否；id：是）',
    PRIMARY KEY (`id`),
    INDEX `idx_create_user`(`create_user`),
    INDEX `idx_update_user`(`update_user`),
    INDEX `idx_deleted`(`deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='公告表';

CREATE TABLE IF NOT EXISTS `sys_notice_log` (
    `notice_id` bigint NOT NULL COMMENT '公告ID',
    `user_id`   bigint NOT NULL COMMENT '用户ID',
    `read_time` datetime   DEFAULT NULL COMMENT '读取时间',
    PRIMARY KEY (`notice_id`, `user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='公告日志表';

CREATE TABLE IF NOT EXISTS `sys_storage` (
    `id`                         bigint       AUTO_INCREMENT              COMMENT 'ID',
    `name`                       varchar(100) NOT NULL                    COMMENT '名称',
    `code`                       varchar(30)  NOT NULL                    COMMENT '编码',
    `type`                       tinyint      UNSIGNED NOT NULL DEFAULT 1 COMMENT '类型（1：本地存储；2：对象存储）',
    `access_key`                 varchar(255) DEFAULT NULL                COMMENT 'Access Key',
    `secret_key`                 varchar(255) DEFAULT NULL                COMMENT 'Secret Key',
    `endpoint`                   varchar(255) DEFAULT NULL                COMMENT 'Endpoint',
    `bucket_name`                varchar(255) NOT NULL                    COMMENT 'Bucket',
    `domain`                     varchar(255) DEFAULT NULL                COMMENT '域名',
    `multipart_upload_threshold` bigint       DEFAULT NULL                COMMENT '分片上传阈值（字节）',
    `multipart_upload_part_size` bigint       DEFAULT NULL                COMMENT '分片上传大小（字节）',
    `multipart_temp_dir`         varchar(255) DEFAULT NULL                COMMENT '本地分片临时目录',
    `recycle_bin_enabled`        bit(1)       NOT NULL DEFAULT b'1'       COMMENT '启用回收站',
    `recycle_bin_path`           varchar(255) DEFAULT NULL                COMMENT '回收站路径',
    `description`                varchar(200) DEFAULT NULL                COMMENT '描述',
    `is_default`                 bit(1)       NOT NULL DEFAULT b'0'       COMMENT '是否为默认存储',
    `sort`                       int          NOT NULL DEFAULT 999        COMMENT '排序',
    `status`                     tinyint      UNSIGNED NOT NULL DEFAULT 1 COMMENT '状态（1：启用；2：禁用）',
    `create_user`                bigint       NOT NULL                    COMMENT '创建人',
    `create_time`                datetime     NOT NULL                    COMMENT '创建时间',
    `update_user`                bigint       DEFAULT NULL                COMMENT '修改人',
    `update_time`                datetime     DEFAULT NULL                COMMENT '修改时间',
    `deleted`                    bigint       NOT NULL DEFAULT 0          COMMENT '是否已删除（0：否；id：是）',
    PRIMARY KEY (`id`),
    UNIQUE INDEX `uk_code`(`code`, `deleted`),
    INDEX `idx_create_user`(`create_user`),
    INDEX `idx_update_user`(`update_user`),
    INDEX `idx_deleted`(`deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='存储表';

CREATE TABLE IF NOT EXISTS `sys_file` (
    `id`                 bigint       AUTO_INCREMENT              COMMENT 'ID',
    `name`               varchar(255) NOT NULL                    COMMENT '名称',
    `original_name`      varchar(255) NOT NULL                    COMMENT '原始名称',
    `size`               bigint       DEFAULT NULL                COMMENT '大小（字节）',
    `parent_path`        varchar(512) NOT NULL DEFAULT '/'        COMMENT '上级目录',
    `path`               varchar(512) NOT NULL                    COMMENT '路径',
    `extension`          varchar(32)  DEFAULT NULL                COMMENT '扩展名',
    `content_type`       varchar(255) DEFAULT NULL                COMMENT '内容类型',
    `type`               tinyint      UNSIGNED NOT NULL DEFAULT 1 COMMENT '类型（0: 目录；1：其他；2：图片；3：文档；4：视频；5：音频）',
    `sha256`             varchar(256) DEFAULT NULL                COMMENT 'SHA256值',
    `metadata`           text         DEFAULT NULL                COMMENT '元数据',
    `thumbnail_name`     varchar(255) DEFAULT NULL                COMMENT '缩略图名称',
    `thumbnail_size`     bigint       DEFAULT NULL                COMMENT '缩略图大小（字节)',
    `thumbnail_metadata` text         DEFAULT NULL                COMMENT '缩略图元数据',
    `storage_id`         bigint       NOT NULL                    COMMENT '存储ID',
    `create_user`        bigint       NOT NULL                    COMMENT '创建人',
    `create_time`        datetime     NOT NULL                    COMMENT '创建时间',
    `update_user`        bigint       DEFAULT NULL                COMMENT '修改人',
    `update_time`        datetime     DEFAULT NULL                COMMENT '修改时间',
    `deleted`            bigint       NOT NULL DEFAULT 0          COMMENT '是否已删除（0：否；id：是）',
    PRIMARY KEY (`id`),
    INDEX `idx_type`(`type`),
    INDEX `idx_sha256`(`sha256`),
    INDEX `idx_storage_id`(`storage_id`),
    INDEX `idx_create_user`(`create_user`),
    INDEX `idx_update_user`(`update_user`),
    INDEX `idx_deleted`(`deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='文件表';

CREATE TABLE IF NOT EXISTS `sys_client` (
    `id`                   bigint      AUTO_INCREMENT              COMMENT 'ID',
    `client_id`            varchar(50) NOT NULL                    COMMENT '客户端ID',
    `client_type`          varchar(50) NOT NULL                    COMMENT '客户端类型',
    `auth_type`            json        NOT NULL                    COMMENT '认证类型',
    `active_timeout`       bigint      NOT NULL DEFAULT -1         COMMENT 'Token最低活跃频率（单位：秒，-1：不限制，永不冻结）',
    `timeout`              bigint      NOT NULL DEFAULT 2592000    COMMENT 'Token有效期（单位：秒，-1：永不过期）',
    `is_concurrent`        bit(1)      NOT NULL DEFAULT b'1'       COMMENT '是否允许同一账号多地同时登录（true：允许；false：新登录挤掉旧登录）',
    `replaced_range`       varchar(20) DEFAULT NULL                COMMENT '顶人下线的范围（CURR_DEVICE_TYPE：当前客户端类型；ALL_DEVICE_TYPE：所有客户端类型）',
    `max_login_count`      int         NOT NULL DEFAULT -1         COMMENT '同一账号最大登录数量（-1：不限制，只有在 isConcurrent=true，isShare=false 时才有效）',
    `overflow_logout_mode` varchar(20) DEFAULT NULL                COMMENT '溢出人数的下线方式（LOGOUT：注销下线；KICKOUT：踢人下线；REPLACED：顶人下线）',
    `status`               tinyint     UNSIGNED NOT NULL DEFAULT 1 COMMENT '状态（1：启用；2：禁用）',
    `create_user`          bigint      NOT NULL                    COMMENT '创建人',
    `create_time`          datetime    NOT NULL                    COMMENT '创建时间',
    `update_user`          bigint      DEFAULT NULL                COMMENT '修改人',
    `update_time`          datetime    DEFAULT NULL                COMMENT '修改时间',
    `deleted`              bigint      NOT NULL DEFAULT 0          COMMENT '是否已删除（0：否；id：是）',
    PRIMARY KEY (`id`),
    UNIQUE INDEX `uk_client_id`(`client_id`, `deleted`),
    INDEX `idx_create_user`(`create_user`),
    INDEX `idx_update_user`(`update_user`),
    INDEX `idx_deleted`(`deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户端表';

CREATE TABLE IF NOT EXISTS `sys_sms_config`  (
    `id`              bigint       AUTO_INCREMENT              COMMENT 'ID',
    `name`            varchar(100) NOT NULL                    COMMENT '名称',
    `supplier`        varchar(50)  NOT NULL                    COMMENT '厂商',
    `access_key`      varchar(255) NOT NULL                    COMMENT 'Access Key',
    `secret_key`      varchar(255) NOT NULL                    COMMENT 'Secret Key',
    `signature`       varchar(100) DEFAULT NULL                COMMENT '短信签名',
    `template_id`     varchar(50)  DEFAULT NULL                COMMENT '模板ID',
    `weight`          int          DEFAULT NULL                COMMENT '负载均衡权重',
    `retry_interval`  int          DEFAULT NULL                COMMENT '重试间隔（单位：秒）',
    `max_retries`     int          DEFAULT NULL                COMMENT '重试次数',
    `maximum`         int          DEFAULT NULL                COMMENT '发送上限',
    `supplier_config` text         DEFAULT NULL                COMMENT '各个厂商独立配置',
    `is_default`      bit(1)       NOT NULL DEFAULT b'0'       COMMENT '是否为默认配置',
    `status`          tinyint      UNSIGNED NOT NULL DEFAULT 1 COMMENT '状态（1：启用；2：禁用）',
    `create_user`     bigint       NOT NULL                    COMMENT '创建人',
    `create_time`     datetime     NOT NULL                    COMMENT '创建时间',
    `update_user`     bigint       DEFAULT NULL                COMMENT '修改人',
    `update_time`     datetime     DEFAULT NULL                COMMENT '修改时间',
    `deleted`         bigint       NOT NULL DEFAULT 0          COMMENT '是否已删除（0：否；id：是）',
    PRIMARY KEY (`id`),
    INDEX `idx_create_user`(`create_user`),
    INDEX `idx_update_user`(`update_user`),
    INDEX `idx_deleted`(`deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='短信配置表';

CREATE TABLE IF NOT EXISTS `sys_sms_log`  (
    `id`          bigint      AUTO_INCREMENT              COMMENT 'ID',
    `config_id`   bigint      NOT NULL                    COMMENT '配置ID',
    `phone`       varchar(25) NOT NULL                    COMMENT '手机号',
    `params`      text        DEFAULT NULL                COMMENT '参数配置',
    `status`      tinyint     UNSIGNED NOT NULL DEFAULT 1 COMMENT '发送状态（1：成功；2：失败）',
    `res_msg`     text        DEFAULT NULL                COMMENT '返回数据',
    `create_user` bigint      NOT NULL                    COMMENT '创建人',
    `create_time` datetime    NOT NULL                    COMMENT '创建时间',
    PRIMARY KEY (`id`),
    INDEX `idx_config_id`(`config_id`),
    INDEX `idx_create_user`(`create_user`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='短信日志表';

-- changeset luoqiz:refresh-token-timeout-client-field-mysql
-- comment 客户端 Refresh Token 策略字段
-- preconditions onFail:MARK_RAN
-- precondition-sql-check expectedResult:0 SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'sys_client' AND column_name = 'refresh_token_timeout'
ALTER TABLE `sys_client`
    ADD COLUMN `refresh_token_timeout` bigint NOT NULL DEFAULT 2592000
        COMMENT 'Refresh Token 绝对有效期（单位：秒）';

-- changeset luoqiz:refresh-token-mode-client-field-mysql
-- comment 客户端 Refresh Token 策略字段
-- preconditions onFail:MARK_RAN
-- precondition-sql-check expectedResult:0 SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'sys_client' AND column_name = 'refresh_token_mode'
ALTER TABLE `sys_client`
    ADD COLUMN `refresh_token_mode` varchar(16) NOT NULL DEFAULT 'COOKIE'
        COMMENT 'Refresh Token 传输模式（COOKIE：浏览器；BODY：App/小程序）';

-- changeset luoqiz:refresh-token-mode-by-client-type-mysql
-- comment 存量 App/小程序客户端默认使用 BODY 传输 Refresh Token，避免升级后无法获取 Refresh Token
-- preconditions onFail:MARK_RAN
-- precondition-sql-check expectedResult:1 SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'sys_client' AND column_name = 'refresh_token_mode'
UPDATE `sys_client`
    SET `refresh_token_mode` = 'BODY'
    WHERE `client_type` IN ('ANDROID', 'XCX');

-- changeset luoqiz:refresh-token-idle-timeout-client-field-mysql
-- comment 客户端 Refresh Token 闲置失效字段（0：不限制，沿用绝对有效期）
-- preconditions onFail:MARK_RAN
-- precondition-sql-check expectedResult:0 SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'sys_client' AND column_name = 'refresh_token_idle_timeout'
ALTER TABLE `sys_client`
    ADD COLUMN `refresh_token_idle_timeout` bigint NOT NULL DEFAULT 0
        COMMENT 'Refresh Token 闲置失效（单位：秒，0：不限制）';

-- changeset luoqiz:file-path-index-mysql
-- comment 文件路径索引（URL 出口装配与按 path 精确删除均按 path 等值查询）
-- preconditions onFail:MARK_RAN
-- precondition-sql-check expectedResult:0 SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'sys_file' AND index_name = 'idx_file_path'
CREATE INDEX `idx_file_path` ON `sys_file` (`path`);

-- changeset luoqiz:file-thumbnail-index-mysql
-- comment 文件缩略图索引（回收站引用判定、缩略图共享保护与补偿清理均按 storage_id + thumbnail_name 查询）
-- preconditions onFail:MARK_RAN
-- precondition-sql-check expectedResult:0 SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'sys_file' AND index_name = 'idx_storage_thumbnail'
CREATE INDEX `idx_storage_thumbnail` ON `sys_file` (`storage_id`, `thumbnail_name`);

-- changeset charles7c:data-permission-resource-mysql
-- comment 数据权限资源与规则表
CREATE TABLE IF NOT EXISTS `sys_data_resource` (
    `id`            bigint       AUTO_INCREMENT              COMMENT 'ID',
    `resource_key`  varchar(64)  NOT NULL                    COMMENT '资源标识',
    `name`          varchar(64)  NOT NULL                    COMMENT '资源名称',
    `menu_id`       bigint       DEFAULT NULL                COMMENT '关联菜单ID',
    `table_name`    varchar(64)  NOT NULL                    COMMENT '表名',
    `id_column`     varchar(64)  NOT NULL DEFAULT 'id'       COMMENT 'ID 列',
    `dept_column`   varchar(64)  DEFAULT NULL                COMMENT '部门列',
    `owner_column`  varchar(64)  DEFAULT NULL                COMMENT '数据归属人列',
    `admin_exempt`  bit(1)       NOT NULL DEFAULT b'1'       COMMENT '租户管理员是否豁免数据规则',
    `description`   varchar(255) DEFAULT NULL                COMMENT '描述',
    `status`        tinyint      UNSIGNED NOT NULL DEFAULT 1 COMMENT '状态（1：启用；2：禁用）',
    `sort`          int          NOT NULL DEFAULT 1          COMMENT '排序',
    `create_user`   bigint       NOT NULL                    COMMENT '创建人',
    `create_time`   datetime     NOT NULL                    COMMENT '创建时间',
    `update_user`   bigint       DEFAULT NULL                COMMENT '修改人',
    `update_time`   datetime     DEFAULT NULL                COMMENT '修改时间',
    `deleted`       bigint       NOT NULL DEFAULT 0          COMMENT '是否已删除（0：否；id：是）',
    PRIMARY KEY (`id`),
    UNIQUE INDEX `uk_resource_key`(`resource_key`, `deleted`),
    INDEX `idx_create_user`(`create_user`),
    INDEX `idx_update_user`(`update_user`),
    INDEX `idx_deleted`(`deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='数据资源表';

CREATE TABLE IF NOT EXISTS `sys_data_resource_field` (
    `id`           bigint       AUTO_INCREMENT              COMMENT 'ID',
    `resource_id`  bigint       NOT NULL                    COMMENT '资源ID',
    `field_key`    varchar(64)  NOT NULL                    COMMENT '字段标识',
    `field_name`   varchar(64)  NOT NULL                    COMMENT '字段名称',
    `column_name`  varchar(64)  NOT NULL                    COMMENT '列名',
    `value_type`   varchar(16)  NOT NULL DEFAULT 'STRING'   COMMENT '值类型（STRING：字符串；NUMBER：数值；DATE：日期时间）',
    `operators`    varchar(255) DEFAULT NULL                COMMENT '支持的运算符（逗号分隔）',
    `mask_type`    varchar(16)  NOT NULL DEFAULT 'DEFAULT'  COMMENT '脱敏类型',
    `status`       tinyint      UNSIGNED NOT NULL DEFAULT 1 COMMENT '状态（1：启用；2：禁用）',
    `sort`         int          NOT NULL DEFAULT 1          COMMENT '排序',
    `create_user`  bigint       NOT NULL                    COMMENT '创建人',
    `create_time`  datetime     NOT NULL                    COMMENT '创建时间',
    `update_user`  bigint       DEFAULT NULL                COMMENT '修改人',
    `update_time`  datetime     DEFAULT NULL                COMMENT '修改时间',
    `deleted`      bigint       NOT NULL DEFAULT 0          COMMENT '是否已删除（0：否；id：是）',
    PRIMARY KEY (`id`),
    UNIQUE INDEX `uk_resource_field`(`resource_id`, `field_key`, `deleted`),
    INDEX `idx_resource_id`(`resource_id`),
    INDEX `idx_create_user`(`create_user`),
    INDEX `idx_update_user`(`update_user`),
    INDEX `idx_deleted`(`deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='数据资源字段表';

CREATE TABLE IF NOT EXISTS `sys_data_rule` (
    `id`           bigint       AUTO_INCREMENT              COMMENT 'ID',
    `resource_id`  bigint       NOT NULL                    COMMENT '资源ID',
    `name`         varchar(64)  NOT NULL                    COMMENT '规则名称',
    `description`  varchar(255) DEFAULT NULL                COMMENT '描述',
    `status`       tinyint      UNSIGNED NOT NULL DEFAULT 1 COMMENT '状态（1：启用；2：禁用）',
    `sort`         int          NOT NULL DEFAULT 1          COMMENT '排序',
    `create_user`  bigint       NOT NULL                    COMMENT '创建人',
    `create_time`  datetime     NOT NULL                    COMMENT '创建时间',
    `update_user`  bigint       DEFAULT NULL                COMMENT '修改人',
    `update_time`  datetime     DEFAULT NULL                COMMENT '修改时间',
    `deleted`      bigint       NOT NULL DEFAULT 0          COMMENT '是否已删除（0：否；id：是）',
    PRIMARY KEY (`id`),
    INDEX `idx_resource_id`(`resource_id`),
    INDEX `idx_create_user`(`create_user`),
    INDEX `idx_update_user`(`update_user`),
    INDEX `idx_deleted`(`deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='数据规则表';

CREATE TABLE IF NOT EXISTS `sys_data_rule_condition` (
    `id`           bigint       AUTO_INCREMENT              COMMENT 'ID',
    `rule_id`      bigint       NOT NULL                    COMMENT '规则ID',
    `field_key`    varchar(64)  NOT NULL                    COMMENT '字段标识',
    `operator`     varchar(32)  NOT NULL                    COMMENT '运算符',
    `value_type`   varchar(16)  NOT NULL DEFAULT 'STRING'   COMMENT '值类型',
    `value_source` varchar(16)  NOT NULL DEFAULT 'FIXED'    COMMENT '值来源',
    `value`        varchar(255) DEFAULT NULL                COMMENT '条件值',
    `logic`        varchar(8)   NOT NULL DEFAULT 'AND'      COMMENT '与上一个条件的逻辑关系',
    `sort`         int          NOT NULL DEFAULT 1          COMMENT '排序',
    `create_user`  bigint       NOT NULL                    COMMENT '创建人',
    `create_time`  datetime     NOT NULL                    COMMENT '创建时间',
    `update_user`  bigint       DEFAULT NULL                COMMENT '修改人',
    `update_time`  datetime     DEFAULT NULL                COMMENT '修改时间',
    `deleted`      bigint       NOT NULL DEFAULT 0          COMMENT '是否已删除（0：否；id：是）',
    PRIMARY KEY (`id`),
    INDEX `idx_rule_id`(`rule_id`),
    INDEX `idx_create_user`(`create_user`),
    INDEX `idx_update_user`(`update_user`),
    INDEX `idx_deleted`(`deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='数据规则条件表';

CREATE TABLE IF NOT EXISTS `sys_role_data_rule` (
    `id`           bigint   AUTO_INCREMENT COMMENT 'ID',
    `role_id`      bigint   NOT NULL       COMMENT '角色ID',
    `rule_id`      bigint   NOT NULL       COMMENT '规则ID',
    `create_user`  bigint   NOT NULL       COMMENT '创建人',
    `create_time`  datetime NOT NULL       COMMENT '创建时间',
    `update_user`  bigint   DEFAULT NULL   COMMENT '修改人',
    `update_time`  datetime DEFAULT NULL   COMMENT '修改时间',
    `deleted`      bigint   NOT NULL DEFAULT 0 COMMENT '是否已删除（0：否；id：是）',
    PRIMARY KEY (`id`),
    INDEX `idx_role_id`(`role_id`),
    INDEX `idx_rule_id`(`rule_id`),
    INDEX `idx_create_user`(`create_user`),
    INDEX `idx_update_user`(`update_user`),
    INDEX `idx_deleted`(`deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='角色和数据规则关联表';

CREATE TABLE IF NOT EXISTS `sys_role_data_field` (
    `id`                bigint      AUTO_INCREMENT              COMMENT 'ID',
    `role_id`           bigint      NOT NULL                    COMMENT '角色ID',
    `resource_field_id` bigint      NOT NULL                    COMMENT '资源字段ID',
    `access`            tinyint     UNSIGNED NOT NULL DEFAULT 1 COMMENT '访问权限（1：读写；2：只读；3：脱敏；4：隐藏）',
    `create_user`       bigint      NOT NULL                    COMMENT '创建人',
    `create_time`       datetime    NOT NULL                    COMMENT '创建时间',
    `update_user`       bigint      DEFAULT NULL                COMMENT '修改人',
    `update_time`       datetime    DEFAULT NULL                COMMENT '修改时间',
    `deleted`           bigint      NOT NULL DEFAULT 0          COMMENT '是否已删除（0：否；id：是）',
    PRIMARY KEY (`id`),
    INDEX `idx_role_id`(`role_id`),
    INDEX `idx_resource_field_id`(`resource_field_id`),
    INDEX `idx_create_user`(`create_user`),
    INDEX `idx_update_user`(`update_user`),
    INDEX `idx_deleted`(`deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='角色和数据字段访问权限关联表';

-- changeset charles7c:data-permission-resource-data-mysql
-- comment 初始化用户数据资源
INSERT INTO `sys_data_resource`
(`id`, `resource_key`, `name`, `menu_id`, `table_name`, `id_column`, `dept_column`, `owner_column`, `admin_exempt`, `description`, `status`, `sort`, `create_user`, `create_time`)
VALUES
(1, 'system.user', '用户管理', 1010, 'sys_user', 'id', 'dept_id', 'create_user', b'1', '用户数据行权限和敏感字段权限', 1, 1, 1, NOW());

INSERT INTO `sys_data_resource_field`
(`id`, `resource_id`, `field_key`, `field_name`, `column_name`, `value_type`, `operators`, `mask_type`, `status`, `sort`, `create_user`, `create_time`)
VALUES
(1, 1, 'username', '用户名', 'username', 'STRING', 'EQ,NE,LIKE,IN', 'DEFAULT', 1, 1, 1, NOW()),
(2, 1, 'nickname', '昵称', 'nickname', 'STRING', 'EQ,NE,LIKE,IN', 'DEFAULT', 1, 2, 1, NOW()),
(3, 1, 'phone', '手机号码', 'phone', 'STRING', 'EQ,NE,LIKE,IN', 'MOBILE_PHONE', 1, 3, 1, NOW()),
(4, 1, 'email', '邮箱', 'email', 'STRING', 'EQ,NE,LIKE,IN', 'EMAIL', 1, 4, 1, NOW()),
(5, 1, 'description', '描述', 'description', 'STRING', 'EQ,NE,LIKE', 'DEFAULT', 1, 5, 1, NOW()),
(6, 1, 'status', '状态', 'status', 'NUMBER', 'EQ,NE,IN', 'DEFAULT', 1, 6, 1, NOW()),
(7, 1, 'deptId', '部门', 'dept_id', 'NUMBER', 'EQ,NE,IN', 'DEFAULT', 1, 7, 1, NOW()),
(8, 1, 'createUser', '创建人', 'create_user', 'NUMBER', 'EQ,NE,IN', 'DEFAULT', 1, 8, 1, NOW()),
(9, 1, 'createTime', '创建时间', 'create_time', 'DATE', 'EQ,NE,GT,GE,LT,LE', 'DEFAULT', 1, 9, 1, NOW()),
(10, 1, 'updateTime', '更新时间', 'update_time', 'DATE', 'EQ,NE,GT,GE,LT,LE', 'DEFAULT', 1, 10, 1, NOW());

-- changeset charles7c:data-permission-encrypted-field-mysql
-- comment 标记加密字段并限制为密文可用的等值运算符
ALTER TABLE `sys_data_resource_field`
    ADD COLUMN `encrypted` tinyint(1) NOT NULL DEFAULT 0 COMMENT '是否加密（0：否；1：是）' AFTER `operators`;
UPDATE `sys_data_resource_field`
SET `encrypted` = 1, `operators` = 'EQ,NE,IN,NOT_IN'
WHERE `resource_id` = 1 AND `field_key` IN ('phone', 'email');

-- changeset charles7c:data-permission-dept-resource-mysql
-- comment 初始化部门数据资源
INSERT INTO `sys_data_resource`
(`id`, `resource_key`, `name`, `menu_id`, `table_name`, `id_column`, `dept_column`, `owner_column`, `admin_exempt`, `description`, `status`, `sort`, `create_user`, `create_time`)
VALUES
(2, 'system.dept', '部门管理', 1070, 'sys_dept', 'id', 'id', 'create_user', b'1', '部门数据行权限', 1, 2, 1, NOW());

INSERT INTO `sys_data_resource_field`
(`id`, `resource_id`, `field_key`, `field_name`, `column_name`, `value_type`, `operators`, `mask_type`, `status`, `sort`, `create_user`, `create_time`)
VALUES
(11, 2, 'name', '部门名称', 'name', 'STRING', 'EQ,NE,LIKE,IN', 'DEFAULT', 1, 1, 1, NOW()),
(12, 2, 'parentId', '上级部门', 'parent_id', 'NUMBER', 'EQ,NE,IN', 'DEFAULT', 1, 2, 1, NOW()),
(13, 2, 'description', '描述', 'description', 'STRING', 'EQ,NE,LIKE', 'DEFAULT', 1, 3, 1, NOW()),
(14, 2, 'status', '状态', 'status', 'NUMBER', 'EQ,NE,IN', 'DEFAULT', 1, 4, 1, NOW()),
(15, 2, 'sort', '排序', 'sort', 'NUMBER', 'EQ,NE,GT,GE,LT,LE', 'DEFAULT', 1, 5, 1, NOW()),
(16, 2, 'createUser', '创建人', 'create_user', 'NUMBER', 'EQ,NE,IN', 'DEFAULT', 1, 6, 1, NOW()),
(17, 2, 'createTime', '创建时间', 'create_time', 'DATE', 'EQ,NE,GT,GE,LT,LE', 'DEFAULT', 1, 7, 1, NOW()),
(18, 2, 'updateTime', '更新时间', 'update_time', 'DATE', 'EQ,NE,GT,GE,LT,LE', 'DEFAULT', 1, 8, 1, NOW());

-- changeset charles7c:data-permission-field-writable-mysql
-- comment 标记字段是否允许配置读写并限制系统维护字段写入
ALTER TABLE `sys_data_resource_field`
    ADD COLUMN `writable` tinyint(1) NOT NULL DEFAULT 1 COMMENT '是否允许写入（0：否；1：是）' AFTER `encrypted`;
UPDATE `sys_data_resource_field`
SET `writable` = 0
WHERE (`resource_id` = 1 AND `field_key` IN ('createUser', 'createTime', 'updateTime'))
   OR (`resource_id` = 2 AND `field_key` IN ('createUser', 'createTime', 'updateTime'));

-- changeset charles7c:message-log-deleted-mysql
-- preconditions onFail:MARK_RAN
-- precondition-sql-check expectedResult:0 SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'sys_message_log' AND column_name = 'is_deleted'
-- comment 消息日志增加个人删除状态（不删除共享消息本体）
ALTER TABLE `sys_message_log`
    ADD COLUMN `is_deleted` tinyint(1) NOT NULL DEFAULT 0 COMMENT '是否已删除（0：否；1：是）' AFTER `read_time`;


-- changeset charles7c:session-refresh-task-mysql
-- comment 新增会话刷新补偿任务表
CREATE TABLE IF NOT EXISTS `sys_session_refresh_task` (
    `id`           bigint   AUTO_INCREMENT COMMENT 'ID',
    `tenant_id`    bigint   NOT NULL DEFAULT 0 COMMENT '租户ID',
    `user_id`      bigint   NOT NULL       COMMENT '用户ID',
    `retry_count`  int      NOT NULL DEFAULT 0 COMMENT '重试次数',
    `create_user`  bigint   DEFAULT NULL   COMMENT '创建人',
    `create_time`  datetime NOT NULL       COMMENT '创建时间',
    `update_user`  bigint   DEFAULT NULL   COMMENT '修改人',
    `update_time`  datetime DEFAULT NULL   COMMENT '修改时间',
    `deleted`      bigint   NOT NULL DEFAULT 0 COMMENT '是否已删除（0：否；id：是）',
    PRIMARY KEY (`id`),
    INDEX `idx_tenant_user` (`tenant_id`, `user_id`),
    INDEX `idx_deleted` (`deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='会话刷新补偿任务表';

-- changeset charles7c:session-refresh-task-retry-mysql
-- comment 会话刷新补偿任务增加任务类型、公平调度时间与待处理索引
ALTER TABLE `sys_session_refresh_task`
    ADD COLUMN `task_type` varchar(16) NOT NULL DEFAULT 'REFRESH' COMMENT '任务类型' AFTER `user_id`,
    ADD COLUMN `next_retry_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '下次可重试时间' AFTER `retry_count`,
    ADD INDEX `idx_pending` (`deleted`, `next_retry_time`, `id`);

-- changeset charles7c:session-refresh-task-claim-mysql
-- comment 会话刷新补偿任务增加认领租约与撤销标记
ALTER TABLE `sys_session_refresh_task`
    ADD COLUMN `claim_token` varchar(64) DEFAULT NULL COMMENT '认领令牌' AFTER `next_retry_time`,
    ADD COLUMN `claim_until` datetime DEFAULT NULL COMMENT '认领租约截止时间' AFTER `claim_token`,
    ADD COLUMN `revoke_required` int NOT NULL DEFAULT 0 COMMENT '是否需要撤销刷新会话（0：否；1：是）' AFTER `claim_until`;

-- changeset charles7c:session-refresh-task-compensation-stage-mysql
-- comment 会话刷新补偿任务扩展失效补偿阶段（0：无需补偿；1：仅需撤销；2：需完整踢出与撤销）
ALTER TABLE `sys_session_refresh_task`
    MODIFY COLUMN `revoke_required` int NOT NULL DEFAULT 0 COMMENT '失效补偿阶段（0：无需补偿；1：踢出已完成仅需撤销；2：需完整踢出与撤销）';
