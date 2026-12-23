#!/usr/bin/env bash
# 运行 L3 API 黑盒测试（@Tag("api")），目标为 scripts/test/up.sh 起的独立实例
# 用法：bash scripts/test/api-smoke.sh [--base-url http://127.0.0.1:18020]
# base-url 优先级：--base-url 参数 > docker/test/.ports.env > 默认 18020（计划 4.4）
# 第二实例：本地脚本实例自动读取 .ports.env 的 APP_PORT_2，或由 API_BASE_URL_2 显式覆盖；
# 外部目标必须显式提供 API_BASE_URL_2，且两地址不能相同
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
COMPOSE_FILE="$REPO_ROOT/docker/docker-compose-test.yml"
TEST_DIR="$REPO_ROOT/docker/test"
ENV_FILE="$TEST_DIR/.env"
PORTS_FILE="$TEST_DIR/.ports.env"
# 清理目标固定（评审 F4）：环境文件不可改写项目名
readonly PROJECT="continew-admin-test"

to_host_path() {
    if command -v cygpath >/dev/null 2>&1; then
        cygpath -m "$1"
    else
        printf '%s\n' "$1"
    fi
}

# 按 Compose dotenv 语义读键（评审 F4）：环境文件不进 shell 执行，只白名单取值。
# KEY=VALUE 单行、去除两端引号与空白、# 开头为注释；未命中时输出空。
dotenv_get() {
    local key="$1" file="${2:-$PORTS_FILE}" line
    [[ -f "$file" ]] || return 0
    while IFS= read -r line; do
        line="${line%%#*}"
        [[ "$line" == "$key="* ]] || continue
        line="${line#*=}"
        line="${line#"${line%%[![:space:]]*}"}"
        line="${line%"${line##*[![:space:]]}"}"
        line="${line%\"}" && line="${line#\"}"
        line="${line%\'}" && line="${line#\'}"
        printf '%s\n' "$line"
        return 0
    done < "$file"
}

ENV_SOURCE="$ENV_FILE"
if [[ ! -f "$ENV_SOURCE" ]]; then
    ENV_SOURCE="$TEST_DIR/.env.example"
fi
ENV_FILE_DOCKER="$(to_host_path "$ENV_SOURCE")"

# 所有 compose 调用统一 -f 绝对路径 + -p 项目名（与 up.sh 一致）
compose() {
    local env_args=(--env-file "$ENV_FILE_DOCKER")
    if [[ -f "$PORTS_FILE" ]]; then
        env_args+=(--env-file "$(to_host_path "$PORTS_FILE")")
    fi
    # 全局选项（--env-file/-f/-p）必须全部位于子命令之前，理由同 up.sh 的 compose()
    docker compose "${env_args[@]}" -f "$(to_host_path "$COMPOSE_FILE")" -p "$PROJECT" "$@"
}

normalize_url() {
    local url="$1"
    url="${url#"${url%%[![:space:]]*}"}"
    url="${url%"${url##*[![:space:]]}"}"
    while [[ "$url" == */ ]]; do
        url="${url%/}"
    done
    printf '%s\n' "$url"
}

# 仅用于判等：统一回环别名、大小写与默认端口，避免 127.0.0.1/localhost 等写法绕过双实例检查
canonical_url() {
    local url="$1" scheme authority host port path
    if [[ ! "$url" =~ ^([^:]+)://([^/]+)(/.*)?$ ]]; then
        printf '%s\n' "$url"
        return 0
    fi
    scheme="$(printf '%s' "${BASH_REMATCH[1]}" | tr '[:upper:]' '[:lower:]')"
    authority="${BASH_REMATCH[2]}"
    path="${BASH_REMATCH[3]:-}"
    if [[ "$authority" =~ ^\[(.+)\]:([0-9]+)$ ]]; then
        host="${BASH_REMATCH[1]}"
        port="${BASH_REMATCH[2]}"
    elif [[ "$authority" =~ ^\[([^]]+)\]$ ]]; then
        host="${BASH_REMATCH[1]}"
        port=""
    elif [[ "$authority" =~ ^([^:]+):([0-9]+)$ ]]; then
        host="${BASH_REMATCH[1]}"
        port="${BASH_REMATCH[2]}"
    else
        host="$authority"
        port=""
    fi
    host="$(printf '%s' "$host" | tr '[:upper:]' '[:lower:]')"
    case "$host" in
        localhost|127.0.0.1|::1) host="127.0.0.1" ;;
    esac
    if [[ -z "$port" ]]; then
        if [[ "$scheme" == "https" ]]; then
            port="443"
        else
            port="80"
        fi
    fi
    if [[ ( "$scheme" == "http" && "$port" == "80" ) \
        || ( "$scheme" == "https" && "$port" == "443" ) ]]; then
        port=""
    fi
    while [[ "$path" == */ ]]; do
        path="${path%/}"
    done
    if [[ -n "$port" ]]; then
        printf '%s://%s:%s%s\n' "$scheme" "$host" "$port" "$path"
    else
        printf '%s://%s%s\n' "$scheme" "$host" "$path"
    fi
}

BASE_URL=""
if [[ "${1:-}" == "--base-url" ]]; then
    if [[ $# -lt 2 || -z "${2:-}" ]]; then
        echo "错误：--base-url 需要一个 URL 参数" >&2
        exit 1
    fi
    BASE_URL="$2"
elif [[ -n "${1:-}" ]]; then
    echo "未知参数：$1（支持 --base-url <url>）" >&2
    exit 1
fi

if [[ -z "$BASE_URL" ]]; then
    # 端口读键不做 source（评审 F4）；优先级与文件头注释一致：--base-url > .ports.env > 默认值
    APP_PORT="$(dotenv_get APP_PORT)"
    BASE_URL="http://127.0.0.1:${APP_PORT:-18020}"
fi
BASE_URL="$(normalize_url "${BASE_URL:-http://127.0.0.1:18020}")"
if [[ -z "$BASE_URL" ]]; then
    echo "错误：主实例地址不能为空" >&2
    exit 1
fi

# 判定目标是否脚本管理的本地实例（评审 F5）：同时核对「本地容器成对运行」与「目标 URL
# 等于 up.sh 探测并记录的本地端口地址」，两个条件都满足才对本地实例执行验证码关闭，
# 且只在这种情况下自动推导第二实例地址；指向外部实例时完全跳过本地 Docker 写操作，
# 且必须显式提供 API_BASE_URL_2，避免把外部令牌发到无关本地服务。
LOCAL_PORT="$(dotenv_get APP_PORT)"
LOCAL_APP_PORT_2=""
IS_LOCAL_TARGET=false
if [[ -n "$LOCAL_PORT" && "$BASE_URL" == "http://127.0.0.1:${LOCAL_PORT}" ]]; then
    IS_LOCAL_TARGET=true
    LOCAL_APP_PORT_2="$(dotenv_get APP_PORT_2)"
    if [[ -z "$LOCAL_APP_PORT_2" || "$LOCAL_APP_PORT_2" == "$LOCAL_PORT" ]]; then
        echo "错误：$PORTS_FILE 缺少可用的 APP_PORT_2 记录，无法确认本地第二实例端口；请重新执行 scripts/test/up.sh" >&2
        exit 1
    fi
    STATUS="$(compose --profile mount --profile build ps --format '{{.Service}} {{.State}}' 2>/dev/null || true)"
    MOUNT_READY=false
    BUILD_READY=false
    if grep -Fxq 'app-test running' <<<"$STATUS" \
        && grep -Fxq 'app-test-2 running' <<<"$STATUS"; then
        MOUNT_READY=true
    fi
    if grep -Fxq 'app-test-built running' <<<"$STATUS" \
        && grep -Fxq 'app-test-built-2 running' <<<"$STATUS"; then
        BUILD_READY=true
    fi
    if [[ "$MOUNT_READY" == true && "$BUILD_READY" == true ]]; then
        echo "错误：挂载模式与构建模式应用实例同时运行，无法确认目标端口归属；请先执行 bash scripts/test/down.sh 清理" >&2
        exit 1
    elif [[ "$MOUNT_READY" == true ]]; then
        PRIMARY_SERVICE="app-test"
        SECONDARY_SERVICE="app-test-2"
    elif [[ "$BUILD_READY" == true ]]; then
        PRIMARY_SERVICE="app-test-built"
        SECONDARY_SERVICE="app-test-built-2"
    else
        echo "错误：目标 $BASE_URL 与本地 .ports.env 记录一致，但脚本管理的两个应用实例未同时运行；请重新执行 scripts/test/up.sh" >&2
        exit 1
    fi
    if ! grep -Fxq 'mysql-test running' <<<"$STATUS" \
        || ! grep -Fxq 'redis-test running' <<<"$STATUS"; then
        echo "错误：本地 MySQL/Redis 测试容器未运行，无法对本地实例关闭验证码" >&2
        exit 1
    fi
    ACTUAL_PRIMARY_PORT="$(compose --profile mount --profile build port "$PRIMARY_SERVICE" 18020 2>/dev/null | tr -d '\r' || true)"
    ACTUAL_SECONDARY_PORT="$(compose --profile mount --profile build port "$SECONDARY_SERVICE" 18020 2>/dev/null | tr -d '\r' || true)"
    if [[ "$ACTUAL_PRIMARY_PORT" != "127.0.0.1:${LOCAL_PORT}" \
        || "$ACTUAL_SECONDARY_PORT" != "127.0.0.1:${LOCAL_APP_PORT_2}" ]]; then
        echo "错误：本地容器端口映射与 .ports.env 记录不一致（期望 127.0.0.1:${LOCAL_PORT} / 127.0.0.1:${LOCAL_APP_PORT_2}，实际：${ACTUAL_PRIMARY_PORT:-无} / ${ACTUAL_SECONDARY_PORT:-无}）；请重新执行 scripts/test/up.sh" >&2
        exit 1
    fi
fi

SECOND_BASE_URL="$(normalize_url "${API_BASE_URL_2:-}")"
if [[ "$IS_LOCAL_TARGET" == true ]]; then
    LOCAL_SECOND_BASE_URL="http://127.0.0.1:${LOCAL_APP_PORT_2}"
    if [[ -n "$SECOND_BASE_URL" \
        && "$(canonical_url "$SECOND_BASE_URL")" != "$(canonical_url "$LOCAL_SECOND_BASE_URL")" ]]; then
        echo "错误：本地目标已由 scripts/test/up.sh 管理，API_BASE_URL_2 必须指向本地第二实例（$LOCAL_SECOND_BASE_URL），当前为 $SECOND_BASE_URL" >&2
        exit 1
    fi
    SECOND_BASE_URL="$LOCAL_SECOND_BASE_URL"
elif [[ -z "$SECOND_BASE_URL" ]]; then
    echo "错误：测试目标不是脚本管理的本地实例，必须显式设置 API_BASE_URL_2 指向第二实例" >&2
    exit 1
fi
if [[ -z "$SECOND_BASE_URL" ]]; then
    echo "错误：第二实例地址不能为空" >&2
    exit 1
fi
if [[ "$(canonical_url "$BASE_URL")" == "$(canonical_url "$SECOND_BASE_URL")" ]]; then
    echo "错误：主实例与第二实例地址指向同一目标（$BASE_URL / $SECOND_BASE_URL），请检查 API_BASE_URL_2 / .ports.env" >&2
    exit 1
fi
echo "L3 测试目标：$BASE_URL（第二实例：$SECOND_BASE_URL）"

if [[ "$IS_LOCAL_TARGET" == true ]]; then
    echo "关闭登录验证码（sys_option.LOGIN_CAPTCHA_ENABLED）..."
    # 密码经 MYSQL_PWD 环境变量传入（与 Redis 侧 REDISCLI_AUTH 同理），不进 ps/命令行
    compose exec -T mysql-test sh -c "MYSQL_PWD=\"\$MYSQL_ROOT_PASSWORD\" mysql -uroot continew_admin -e \"UPDATE sys_option SET value='0' WHERE code='LOGIN_CAPTCHA_ENABLED'\"" >/dev/null
    compose exec -T redis-test sh -c 'REDISCLI_AUTH="$REDIS_PASSWORD" redis-cli DEL "OPTION:LOGIN_CAPTCHA_ENABLED"' >/dev/null
else
    echo "提示：测试目标非脚本管理的本地实例，跳过验证码关闭（外部实例需自行关闭验证码）"
fi

# 测试侧读取优先级：系统属性 > 环境变量 > 默认值（计划 T1.2），此处经环境变量传入
export API_BASE_URL="$BASE_URL"
export API_BASE_URL_2="$SECOND_BASE_URL"

cd "$REPO_ROOT"
exec ./mvnw -B -Dapi.base-url="$BASE_URL" -Dapi.base-url-2="$SECOND_BASE_URL" \
    -pl :continew-tests -am -Papi-test test -Dsurefire.failIfNoSpecifiedTests=false
