-- liquibase formatted sql

-- changeset charles7c:1
-- comment 创建分类表
CREATE TABLE IF NOT EXISTS "biz_category" (
    "id"          int8         NOT NULL,
    "parent_id"   int8         NOT NULL DEFAULT 0,
    "name"        varchar(64)  NOT NULL,
    "sort"        int4         NOT NULL DEFAULT 999,
    "status"      int4         NOT NULL DEFAULT 1,
    "description" varchar(200) DEFAULT NULL,
    "cover_url"   varchar(512) DEFAULT NULL,
    "create_user" int8         NOT NULL,
    "create_time" timestamp    NOT NULL,
    "update_user" int8         DEFAULT NULL,
    "update_time" timestamp    DEFAULT NULL,
    "tenant_id"   int8         NOT NULL DEFAULT 0,
    "deleted"     int8         NOT NULL DEFAULT 0,
    PRIMARY KEY ("id")
);
CREATE UNIQUE INDEX "uk_category_name" ON "biz_category" ("name", "parent_id", "deleted", "tenant_id");
CREATE INDEX "idx_category_parent_id" ON "biz_category" ("parent_id");
CREATE INDEX "idx_category_create_user" ON "biz_category" ("create_user");
CREATE INDEX "idx_category_update_user" ON "biz_category" ("update_user");
CREATE INDEX "idx_category_tenant_id" ON "biz_category" ("tenant_id");
CREATE INDEX "idx_category_deleted" ON "biz_category" ("deleted");
COMMENT ON COLUMN "biz_category"."id"          IS 'ID';
COMMENT ON COLUMN "biz_category"."parent_id"   IS '上级ID（0：根节点）';
COMMENT ON COLUMN "biz_category"."name"        IS '名称';
COMMENT ON COLUMN "biz_category"."sort"        IS '排序';
COMMENT ON COLUMN "biz_category"."status"      IS '状态（1：启用；2：禁用）';
COMMENT ON COLUMN "biz_category"."description" IS '描述';
COMMENT ON COLUMN "biz_category"."cover_url"   IS '封面图片 URL';
COMMENT ON COLUMN "biz_category"."create_user" IS '创建人';
COMMENT ON COLUMN "biz_category"."create_time" IS '创建时间';
COMMENT ON COLUMN "biz_category"."update_user" IS '修改人';
COMMENT ON COLUMN "biz_category"."update_time" IS '修改时间';
COMMENT ON COLUMN "biz_category"."tenant_id"   IS '租户ID';
COMMENT ON COLUMN "biz_category"."deleted"     IS '是否已删除（0：否；id：是）';
COMMENT ON TABLE  "biz_category"               IS '分类表';
