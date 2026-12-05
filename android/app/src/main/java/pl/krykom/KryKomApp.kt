package pl.krykom

import android.app.Application
import android.content.Context
import pl.krykom.alarm.AlarmController
import pl.krykom.crypto.KeystoreSigner
import pl.krykom.crypto.Signer
import pl.krykom.crypto.StaffKeyStore
import pl.krykom.data.AppDatabase
import pl.krykom.data.Inbox
import pl.krykom.data.Prefs
import pl.krykom.data.RoomRegistryStore
import pl.krykom.data.RoomRelayStore
import pl.krykom.mesh.Router
import pl.krykom.power.PowerPolicy
import pl.krykom.priority.KeywordDetector
import pl.krykom.proto.Codes
import pl.krykom.registry.Person
import pl.krykom.registry.Registry
import pl.krykom.registry.Trust
import pl.krykom.service.LocationHelper
import pl.krykom.service.MeshEngine
import pl.krykom.service.MeshService
import pl.krykom.service.Messenger

class KryKomApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Graph.init(this)
    }
}

/** Manual dependency graph – one instance of everything per process. */
object Graph {
    lateinit var ctx: Context
    lateinit var prefs: Prefs
    lateinit var db: AppDatabase
    lateinit var registry: Registry
    lateinit var router: Router
    lateinit var keywords: KeywordDetector
    lateinit var power: PowerPolicy
    lateinit var alarm: AlarmController
    lateinit var location: LocationHelper
    lateinit var inbox: Inbox
    lateinit var engine: MeshEngine
    lateinit var messenger: Messenger
    lateinit var staffKeys: StaffKeyStore

    @Volatile var personal: Signer? = null
    @Volatile var staffSigner: Signer? = null

    val myCode: Long? get() = personal?.code

    fun init(app: Context) {
        ctx = app
        prefs = Prefs(app)
        db = AppDatabase.create(app)
        val dao = db.dao()
        val staffPub = app.assets.open("staff_public.key").use { it.readBytes() }
        registry = Registry(RoomRegistryStore(dao), staffPub)
        power = PowerPolicy(app, prefs)
        router = Router(registry, RoomRelayStore(dao),
            relayEnabled = { power.isRelay() }, allowUnknownSos = { prefs.allowUnknownSos }, rateLimits = { prefs.rateLimits })
        keywords = KeywordDetector(app.assets.open("keywords.txt").bufferedReader().readText())
        alarm = AlarmController(app).also { it.createChannels() }
        location = LocationHelper(app)
        staffKeys = StaffKeyStore(app, staffPub)
        personal = if (prefs.registered) KeystoreSigner.load() else null
        staffSigner = if (prefs.staffMode) staffKeys.load() else null

        lateinit var msg: Messenger
        inbox = Inbox(dao, registry, prefs, alarm, location, { myCode }, { m, state, to -> msg.autoStatus(m, state, to) })
        engine = MeshEngine(
            router,
            onAccepted = { s -> inbox.applyControl(s.msg); inbox.onAccepted(s) },
            onOwnForwarded = { ids -> inbox.post { dao.raiseDelivery(ids, 1) } },
            myShortHash = { Codes.shortHash(myCode ?: 0L) },
        )
        msg = Messenger(prefs, registry, engine, inbox, dao, power, location, keywords, { personal }, { staffSigner })
        messenger = msg

        if (prefs.registered && prefs.crisisMode) MeshService.start(app)
    }

    /** First-run registration: create the personal key in Android Keystore. */
    fun register(name: String, phone: String) {
        prefs.name = name
        prefs.phone = phone
        val k = KeystoreSigner.loadOrCreate()
        personal = k
        // Our own entry, so our messages show our name locally.
        registry.add(Person(k.code, k.publicKey, name, phone, Trust.REGISTERED))
        prefs.registered = true
        messenger.sendHello()
    }

    /** Switch to staff mode with an already imported key. Also registers this phone's personal code. */
    fun enterStaffMode(): Boolean {
        val s = staffKeys.load() ?: return false
        staffSigner = s
        prefs.staffMode = true
        personal?.let { me -> messenger.registerPerson(me.code, me.publicKey, prefs.name.ifEmpty { "Sztab" }, prefs.phone) }
        return true
    }

    fun leaveStaffMode() {
        prefs.staffMode = false
        staffSigner = null
    }
}
