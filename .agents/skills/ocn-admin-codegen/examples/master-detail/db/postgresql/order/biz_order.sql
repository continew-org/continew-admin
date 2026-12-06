-- liquibase formatted sql

-- changeset charles7c:1
-- comment 创建订单主表
CREATE TABLE IF NOT EXISTS "biz_order" (
    "id"            int8          NOT NULL,
    "order_no"      varchar(32)   NOT NULL,
    "customer_name" varchar(64)   NOT NULL,
    "order_time"    timestamp     NOT NULL,
    "amount"        decimal(12,2) NOT NULL DEFAULT 0,
    "status"        int4          NOT NULL DEFAULT 1,
    "create_user"   int8          NOT NULL,
    "create_time"   timestamp     NOT NULL,
    "update_user"   int8          DEFAULT NULL,
    "update_time"   timestamp     DEFAULT NULL,
    "tenant_id"     int8          NOT NULL DEFAULT 0,
    "deleted"       int8          NOT NULL DEFAULT 0,
    PRIMARY KEY ("id")
);
CREATE UNIQUE INDEX "uk_order_order_no" ON "biz_order" ("order_no", "deleted", "tenant_id");
CREATE INDEX "idx_order_create_user" ON "biz_order" ("create_user");
CREATE INDEX "idx_order_update_user" ON "biz_order" ("update_user");
CREATE INDEX "idx_order_tenant_id" ON "biz_order" ("tenant_id");
CREATE INDEX "idx_order_deleted" ON "biz_order" ("deleted");
COMMENT ON COLUMN "biz_order"."id"            IS 'ID';
COMMENT ON COLUMN "biz_order"."order_no"      IS '订单号';
COMMENT ON COLUMN "biz_order"."customer_name" IS '客户名称';
COMMENT ON COLUMN "biz_order"."order_time"    IS '下单时间';
COMMENT ON COLUMN "biz_order"."amount"        IS '订单金额';
COMMENT ON COLUMN "biz_order"."status"        IS '状态（1：启用；2：禁用）';
COMMENT ON COLUMN "biz_order"."create_user"   IS '创建人';
COMMENT ON COLUMN "biz_order"."create_time"   IS '创建时间';
COMMENT ON COLUMN "biz_order"."update_user"   IS '修改人';
COMMENT ON COLUMN "biz_order"."update_time"   IS '修改时间';
COMMENT ON COLUMN "biz_order"."tenant_id"     IS '租户ID';
COMMENT ON COLUMN "biz_order"."deleted"       IS '是否已删除（0：否；id：是）';
COMMENT ON TABLE  "biz_order"                 IS '订单表';

-- changeset charles7c:2
-- comment 创建订单明细表
CREATE TABLE IF NOT EXISTS "biz_order_item" (
    "id"           int8          NOT NULL,
    "order_id"     int8          NOT NULL,
    "product_name" varchar(128)  NOT NULL,
    "quantity"     int4          NOT NULL DEFAULT 1,
    "price"        decimal(12,2) NOT NULL DEFAULT 0,
    "sort"         int4          NOT NULL DEFAULT 999,
    "create_user"  int8          NOT NULL,
    "create_time"  timestamp     NOT NULL,
    "update_user"  int8          DEFAULT NULL,
    "update_time"  timestamp     DEFAULT NULL,
    "tenant_id"    int8          NOT NULL DEFAULT 0,
    "deleted"      int8          NOT NULL DEFAULT 0,
    PRIMARY KEY ("id")
);
CREATE INDEX "idx_order_item_order_id" ON "biz_order_item" ("order_id");
CREATE INDEX "idx_order_item_create_user" ON "biz_order_item" ("create_user");
CREATE INDEX "idx_order_item_update_user" ON "biz_order_item" ("update_user");
CREATE INDEX "idx_order_item_tenant_id" ON "biz_order_item" ("tenant_id");
CREATE INDEX "idx_order_item_deleted" ON "biz_order_item" ("deleted");
COMMENT ON COLUMN "biz_order_item"."id"           IS 'ID';
COMMENT ON COLUMN "biz_order_item"."order_id"     IS '订单 ID';
COMMENT ON COLUMN "biz_order_item"."product_name" IS '商品名称';
COMMENT ON COLUMN "biz_order_item"."quantity"     IS '数量';
COMMENT ON COLUMN "biz_order_item"."price"        IS '单价';
COMMENT ON COLUMN "biz_order_item"."sort"         IS '排序';
COMMENT ON COLUMN "biz_order_item"."create_user"  IS '创建人';
COMMENT ON COLUMN "biz_order_item"."create_time"  IS '创建时间';
COMMENT ON COLUMN "biz_order_item"."update_user"  IS '修改人';
COMMENT ON COLUMN "biz_order_item"."update_time"  IS '修改时间';
COMMENT ON COLUMN "biz_order_item"."tenant_id"    IS '租户ID';
COMMENT ON COLUMN "biz_order_item"."deleted"      IS '是否已删除（0：否；id：是）';
COMMENT ON TABLE  "biz_order_item"                IS '订单明细表';
