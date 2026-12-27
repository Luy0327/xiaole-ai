package io.github.luy.xiaoleai.core

/**
 * xiaole-ai 的品牌与 XiaoLe_Ai 服务入口。界面与数据层都从这里取名称和地址，
 * 更换域名或入口时只改这一处。
 */
object MapleBrand {
    const val APP_NAME = "xiaole-ai"
    const val SERVICE_NAME = "XiaoLe_Ai"
    const val SOURCE_REPOSITORY = "Luy0327/xiaole-ai"
    const val SOURCE_URL = "https://github.com/$SOURCE_REPOSITORY"
    const val MAPLE_CODE_SOURCE_URL = "https://github.com/FengQiuFQ/Maple_Code"
    const val ETA_SOURCE_URL = "https://github.com/Mangi-11/Eta"
    const val DSH_GO_SOURCE_URL = "https://github.com/ccch1mneyyy/dsh-Go"
    const val WIRELESS_DEBUGGING_SOURCE_URL = "https://github.com/wangzan101/Mika"

    /** 官网与账户服务站点；留空时关于页不显示官网与支持入口。 */
    const val ACCOUNT_BASE_URL = ""

    /** 推理入口；服务尚未确定，留空，确定后再填。 */
    const val API_BASE_URL = ""

    /** OpenAI 兼容协议的 Base URL；服务尚未确定，留空。 */
    const val OPENAI_BASE_URL = ""

    // 官网子页面地址；官网留空时一并留空。
    const val PRICING_URL = ""
    const val CONNECT_GUIDE_URL = ""
    const val CONSOLE_URL = ""
    const val WALLET_URL = ""
    const val SUPPORT_URL = ""

    /** 官方 Telegram 频道的用户名；留空时关于页不显示频道入口。 */
    const val TELEGRAM_CHANNEL = ""
    const val TELEGRAM_CHANNEL_URL = ""
    const val TELEGRAM_CHANNEL_APP_URI = ""

    /** 推理请求与各网络请求共用的客户端标识。 */
    const val USER_AGENT = "XiaoLe_Ai"

    /**
     * 内置 XiaoLe_Ai 模型服务商的固定 ID。未登录时用户可以手填 API Key；
     * 登录后账户层把推理密钥与模型目录写进同一个服务商，不另建一份。
     */
    const val PROVIDER_ID = "maple-ai"

    /** 账户在服务端自动创建的推理密钥名称前缀，便于用户在控制台识别。 */
    const val ACCOUNT_TOKEN_NAME_PREFIX = "Maple_Code / "
}
