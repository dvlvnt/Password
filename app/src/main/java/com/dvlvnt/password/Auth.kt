package com.dvlvnt.password

import android.app.Activity
import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.*
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

/**
 * Firebase ile kayıt/giriş.
 * - Telefon: SMS kodu Firebase'den gelir. Şifre, telefona bağlı gizli bir e-posta/şifre hesabı olarak eklenir,
 *   böylece sonraki girişler "telefon + şifre" ile yapılır.
 * - E-posta: hesap geçici bir şifreyle açılır, e-postaya doğrulama linki gider; link tıklanınca kullanıcı kendi şifresini koyar.
 */
object Auth {
    val fb: FirebaseAuth get() = FirebaseAuth.getInstance()
    private lateinit var sp: android.content.SharedPreferences

    fun init(c: Context) {
        fb.setLanguageCode("tr")
        sp = runCatching {
            val key = MasterKey.Builder(c).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
            EncryptedSharedPreferences.create(c, "auth", key, EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV, EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
        }.getOrElse { c.getSharedPreferences("auth_plain", Context.MODE_PRIVATE) }
    }

    /** Son giriş yapılan telefon ya da e-posta (bir dahaki açılışta sadece şifre sorulsun diye) */
    var lastId: String?
        get() = sp.getString("last", null)
        set(v) = sp.edit().putString("last", v).apply()
    var lastName: String?
        get() = sp.getString("name", null)
        set(v) = sp.edit().putString("name", v).apply()
    /** E-posta kaydında şifre konana kadar kullanılan geçici şifre */
    private var tempPw: String?
        get() = sp.getString("temp", null)
        set(v) = sp.edit().putString("temp", v).apply()

    fun isEmail(id: String) = id.contains('@')
    fun phoneDigits(p: String) = p.filter(Char::isDigit)
    /** Telefon hesabına bağlanan gizli e-posta (dışarıya hiç mail gitmez) */
    fun phoneMail(phone: String) = phoneDigits(phone) + "@tel.password.app"
    fun loginMail(id: String) = if (isEmail(id)) id.trim().lowercase() else phoneMail(id)

    // ---------------- telefon ----------------

    interface PhoneCb {
        fun sent(verificationId: String, token: PhoneAuthProvider.ForceResendingToken)
        fun auto(cred: PhoneAuthCredential)
        fun failed(msg: String)
    }

    fun sendSms(a: Activity, phone: String, resend: PhoneAuthProvider.ForceResendingToken?, cb: PhoneCb) {
        val b = PhoneAuthOptions.newBuilder(fb)
            .setPhoneNumber(phone).setTimeout(60L, TimeUnit.SECONDS).setActivity(a)
            .setCallbacks(object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                override fun onVerificationCompleted(c: PhoneAuthCredential) = cb.auto(c)
                override fun onVerificationFailed(e: FirebaseException) = cb.failed(msg(e))
                override fun onCodeSent(id: String, t: PhoneAuthProvider.ForceResendingToken) = cb.sent(id, t)
            })
        if (resend != null) b.setForceResendingToken(resend)
        PhoneAuthProvider.verifyPhoneNumber(b.build())
    }

    suspend fun signInPhone(cred: PhoneAuthCredential, name: String?) {
        val u = fb.signInWithCredential(cred).await().user!!
        if (!name.isNullOrBlank() && u.displayName != name) u.updateProfile(userProfileChangeRequest { displayName = name }).await()
    }

    fun credential(verificationId: String, code: String) = PhoneAuthProvider.getCredential(verificationId, code)

    // ---------------- e-posta ----------------

    /** Hesabı geçici şifreyle açar ve doğrulama linki yollar. Hesap zaten varsa false döner. */
    suspend fun registerEmail(email: String, name: String): Boolean {
        val tmp = randomPw()
        return try {
            val u = fb.createUserWithEmailAndPassword(email.trim().lowercase(), tmp).await().user!!
            tempPw = tmp
            u.updateProfile(userProfileChangeRequest { displayName = name }).await()
            u.sendEmailVerification().await()
            true
        } catch (e: FirebaseAuthUserCollisionException) { false }
    }

    suspend fun resendVerification() { fb.currentUser?.sendEmailVerification()?.await() }

    /** Linke tıklandı mı? */
    suspend fun emailVerified(): Boolean {
        val u = fb.currentUser ?: return false
        u.reload().await()
        return fb.currentUser?.isEmailVerified == true
    }

    suspend fun sendReset(email: String) { fb.sendPasswordResetEmail(email.trim().lowercase()).await() }

    // ---------------- şifre ----------------

    /** Giriş yapılmış hesaba şifre koyar ya da şifreyi değiştirir */
    suspend fun setPassword(pw: String) {
        val u = fb.currentUser ?: error("Oturum yok")
        val phone = u.phoneNumber
        val hasPw = u.providerData.any { it.providerId == EmailAuthProvider.PROVIDER_ID }
        try {
            if (!phone.isNullOrBlank() && !hasPw) u.linkWithCredential(EmailAuthProvider.getCredential(phoneMail(phone), pw)).await()
            else u.updatePassword(pw).await()
        } catch (e: FirebaseAuthRecentLoginRequiredException) {
            // e-posta kaydında uzun beklendiyse: geçici şifreyle yeniden doğrula ve tekrar dene
            val t = tempPw ?: throw e
            u.reauthenticate(EmailAuthProvider.getCredential(u.email!!, t)).await()
            u.updatePassword(pw).await()
        }
        tempPw = null
        lastId = phone ?: u.email
        lastName = u.displayName
    }

    suspend fun login(id: String, pw: String) {
        val u = fb.signInWithEmailAndPassword(loginMail(id), pw).await().user!!
        if (u.email?.endsWith("@tel.password.app") != true && !u.isEmailVerified) {
            fb.signOut(); throw IllegalStateException("E-posta adresin henüz doğrulanmamış. Mailindeki linke tıkla.")
        }
        lastId = id.trim(); lastName = u.displayName
    }

    fun logout() { fb.signOut() }
    fun forget() { fb.signOut(); lastId = null; lastName = null; tempPw = null }

    private fun randomPw(): String {
        val r = SecureRandom(); val cs = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!#%"
        return (1..24).map { cs[r.nextInt(cs.length)] }.joinToString("")
    }

    /** Firebase hatalarını anlaşılır Türkçeye çevirir */
    fun msg(e: Throwable): String = when (e) {
        is FirebaseNetworkException -> "İnternet bağlantısı yok."
        is FirebaseTooManyRequestsException -> "Çok fazla deneme yapıldı. Bir süre sonra tekrar dene."
        is FirebaseAuthWeakPasswordException -> "Şifre çok zayıf. En az 8 karakter kullan."
        is FirebaseAuthUserCollisionException -> "Bu hesap zaten kayıtlı. Giriş yap ya da şifremi unuttum'u kullan."
        is FirebaseAuthInvalidUserException -> "Bu bilgilerle kayıtlı hesap yok."
        is FirebaseAuthInvalidCredentialsException -> when (e.errorCode) {
            "ERROR_INVALID_VERIFICATION_CODE" -> "Kod yanlış."
            "ERROR_SESSION_EXPIRED" -> "Kodun süresi doldu. Yeni kod iste."
            "ERROR_INVALID_PHONE_NUMBER" -> "Telefon numarası geçersiz."
            "ERROR_INVALID_EMAIL" -> "E-posta adresi geçersiz."
            else -> "Bilgiler hatalı. Şifreni kontrol et."
        }
        is IllegalStateException -> e.message ?: "Bir sorun çıktı."
        else -> (e.message ?: "").let { m ->
            when {
                "CONFIGURATION_NOT_FOUND" in m.uppercase() -> "Firebase'de giriş yöntemi açık değil. Konsolda Authentication → Başlayın'a bas, sonra Sign-in method'dan Telefon ve E-posta/Şifre'yi aç."
                "OPERATION_NOT_ALLOWED" in m.uppercase() -> "Bu giriş yöntemi Firebase'de kapalı. Sign-in method'dan aç."
                "BILLING" in m.uppercase() -> "SMS gönderimi için Firebase'de ödeme planı (Blaze) açık olmalı. Deneme için test numarasını kullan."
                "QUOTA" in m.uppercase() -> "Bugünlük SMS sınırı doldu."
                "APP_NOT_AUTHORIZED" in m.uppercase() || "MISSING_CLIENT_IDENTIFIER" in m.uppercase() -> "Uygulama Firebase'de tanınmadı (SHA parmak izlerini kontrol et)."
                else -> "Bir sorun çıktı: $m"
            }
        }
    }
}
