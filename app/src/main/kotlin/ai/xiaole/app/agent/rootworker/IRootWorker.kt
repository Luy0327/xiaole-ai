package ai.xiaole.app.agent.rootworker

import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.Parcel

/**
 * Root worker 私有协议（手写 Binder 接口，语义与"接口签名块"一致）。
 *
 * 构建形态说明：AGP 9 的 AIDL 管线未消费 `src/main/aidl`（生成器空转、无产物），
 * 故按 libsu 自身的做法手写 Binder 协议——事务码 + Parcel 编解码，协议语义
 * （方法集、Bundle 信封、每调用 `getCallingUid` 复核）与 typed AIDL 版本完全一致，
 * 将来切回 AIDL 只需换生成物，不改调用方。
 *
 * 方法命名互异（任务取消 cancelTask vs 会话取消 cancelSession）。
 */
internal interface IRootWorker {
    fun submit(bundle: Bundle?): Bundle?
    fun query(sourceType: String?, sourceTaskId: String?): Bundle?
    fun cancelTask(sourceType: String?, sourceTaskId: String?): Bundle?
    fun health(): Bundle?
    fun fetchAuditRing(maxEvents: Int): Bundle?
    fun startSession(bundle: Bundle?): Bundle?
    fun sessionInput(sessionTaskId: String?, data: ByteArray?): Bundle?
    fun sessionOutput(sessionTaskId: String?, maxBytes: Int): Bundle?
    fun sessionResize(sessionTaskId: String?, cols: Int, rows: Int): Bundle?
    fun cancelSession(sessionTaskId: String?): Bundle?
    fun asBinder(): IBinder

    abstract class Stub : Binder(), IRootWorker {
        override fun asBinder(): IBinder = this

        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code != INTERFACE_TRANSACTION) {
                data.enforceInterface(DESCRIPTOR)
            }
            when (code) {
                TRANSACTION_submit -> {
                    val bundle = data.readBundle(javaClass.classLoader)
                    val result = submit(bundle)
                    reply?.writeNoException()
                    reply?.writeBundle(result)
                }
                TRANSACTION_query -> {
                    val result = query(data.readString(), data.readString())
                    reply?.writeNoException()
                    reply?.writeBundle(result)
                }
                TRANSACTION_cancelTask -> {
                    val result = cancelTask(data.readString(), data.readString())
                    reply?.writeNoException()
                    reply?.writeBundle(result)
                }
                TRANSACTION_health -> {
                    val result = health()
                    reply?.writeNoException()
                    reply?.writeBundle(result)
                }
                TRANSACTION_fetchAuditRing -> {
                    val result = fetchAuditRing(data.readInt())
                    reply?.writeNoException()
                    reply?.writeBundle(result)
                }
                TRANSACTION_startSession -> {
                    val bundle = data.readBundle(javaClass.classLoader)
                    val result = startSession(bundle)
                    reply?.writeNoException()
                    reply?.writeBundle(result)
                }
                TRANSACTION_sessionInput -> {
                    val result = sessionInput(data.readString(), data.createByteArray())
                    reply?.writeNoException()
                    reply?.writeBundle(result)
                }
                TRANSACTION_sessionResize -> {
                    val result = sessionResize(data.readString(), data.readInt(), data.readInt())
                    reply?.writeNoException()
                    reply?.writeBundle(result)
                }
                TRANSACTION_sessionOutput -> {
                    val result = sessionOutput(data.readString(), data.readInt())
                    reply?.writeNoException()
                    reply?.writeBundle(result)
                }
                TRANSACTION_cancelSession -> {
                    val result = cancelSession(data.readString())
                    reply?.writeNoException()
                    reply?.writeBundle(result)
                }
                else -> return super.onTransact(code, data, reply, flags)
            }
            return true
        }
    }

    class Proxy(private val remote: IBinder) : IRootWorker {
        override fun asBinder(): IBinder = remote

        override fun submit(bundle: Bundle?): Bundle? =
            transactWithBundle(TRANSACTION_submit) { data -> data.writeBundle(bundle) }

        override fun query(sourceType: String?, sourceTaskId: String?): Bundle? =
            transactWithBundle(TRANSACTION_query) { data ->
                data.writeString(sourceType)
                data.writeString(sourceTaskId)
            }

        override fun cancelTask(sourceType: String?, sourceTaskId: String?): Bundle? =
            transactWithBundle(TRANSACTION_cancelTask) { data ->
                data.writeString(sourceType)
                data.writeString(sourceTaskId)
            }

        override fun health(): Bundle? = transactWithBundle(TRANSACTION_health) { }

        override fun fetchAuditRing(maxEvents: Int): Bundle? =
            transactWithBundle(TRANSACTION_fetchAuditRing) { data -> data.writeInt(maxEvents) }

        override fun startSession(bundle: Bundle?): Bundle? =
            transactWithBundle(TRANSACTION_startSession) { data -> data.writeBundle(bundle) }

        override fun sessionInput(sessionTaskId: String?, data: ByteArray?): Bundle? =
            transactWithBundle(TRANSACTION_sessionInput) { parcel ->
                parcel.writeString(sessionTaskId)
                parcel.writeByteArray(data)
            }

        override fun sessionResize(sessionTaskId: String?, cols: Int, rows: Int): Bundle? =
            transactWithBundle(TRANSACTION_sessionResize) { parcel ->
                parcel.writeString(sessionTaskId)
                parcel.writeInt(cols)
                parcel.writeInt(rows)
            }

        override fun sessionOutput(sessionTaskId: String?, maxBytes: Int): Bundle? =
            transactWithBundle(TRANSACTION_sessionOutput) { parcel ->
                parcel.writeString(sessionTaskId)
                parcel.writeInt(maxBytes)
            }

        override fun cancelSession(sessionTaskId: String?): Bundle? =
            transactWithBundle(TRANSACTION_cancelSession) { data -> data.writeString(sessionTaskId) }

        private fun transactWithBundle(code: Int, writer: (Parcel) -> Unit): Bundle? {
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            return try {
                data.writeInterfaceToken(DESCRIPTOR)
                writer(data)
                remote.transact(code, data, reply, 0)
                reply.readException()
                reply.readBundle(javaClass.classLoader)
            } finally {
                data.recycle()
                reply.recycle()
            }
        }
    }

    companion object {
        const val DESCRIPTOR = "ai.xiaole.app.agent.rootworker.IRootWorker"

        const val TRANSACTION_submit = IBinder.FIRST_CALL_TRANSACTION + 0
        const val TRANSACTION_query = IBinder.FIRST_CALL_TRANSACTION + 1
        const val TRANSACTION_cancelTask = IBinder.FIRST_CALL_TRANSACTION + 2
        const val TRANSACTION_health = IBinder.FIRST_CALL_TRANSACTION + 3
        const val TRANSACTION_fetchAuditRing = IBinder.FIRST_CALL_TRANSACTION + 4
        const val TRANSACTION_startSession = IBinder.FIRST_CALL_TRANSACTION + 5
        const val TRANSACTION_sessionInput = IBinder.FIRST_CALL_TRANSACTION + 6
        const val TRANSACTION_sessionResize = IBinder.FIRST_CALL_TRANSACTION + 7
        const val TRANSACTION_cancelSession = IBinder.FIRST_CALL_TRANSACTION + 8
        const val TRANSACTION_sessionOutput = IBinder.FIRST_CALL_TRANSACTION + 9
    }
}

internal fun IBinder.asRootWorker(): IRootWorker =
    IRootWorker.Stub::class.java.cast(this) ?: IRootWorker.Proxy(this)
