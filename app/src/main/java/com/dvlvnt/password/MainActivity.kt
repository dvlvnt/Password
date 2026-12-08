package com.dvlvnt.password

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ---------------- görünüm ----------------
object C {
    val Bg = Color(0xFFF4F3EF); val Card = Color.White; val Ink = Color(0xFF1B1F2A); val Mute = Color(0xFF6E717A)
    val Line = Color(0xFFDFDDD6); val Navy = Color(0xFF1F2A44); val Gold = Color(0xFFF2B84B); val Red = Color(0xFFB3261E)
    val RedSoft = Color(0xFFF9DEDC); val Green = Color(0xFF2E7D4F)
}
val Manrope = FontFamily(Font(R.font.manrope_500, FontWeight.Medium), Font(R.font.manrope_600, FontWeight.SemiBold), Font(R.font.manrope_700, FontWeight.Bold), Font(R.font.manrope_800, FontWeight.ExtraBold))
object T {
    val title = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp, lineHeight = 33.sp, color = C.Ink, letterSpacing = (-0.4).sp)
    val body = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp, color = C.Ink)
    val bodyB = body.copy(fontWeight = FontWeight.Bold)
    val small = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 19.sp, color = C.Mute)
}

// ---------------- ekranlar ----------------
enum class Purpose { REGISTER, RESET }

sealed interface Scr {
    data object Start : Scr
    data object Register : Scr
    data class Code(val phone: String, val name: String, val purpose: Purpose) : Scr
    data class EmailWait(val email: String) : Scr
    data class SetPw(val purpose: Purpose) : Scr
    data object Login : Scr
    data object Unlock : Scr
    data object Forgot : Scr
    data class ResetSent(val email: String) : Scr
    data object Home : Scr
}

val COUNTRIES = listOf("+90" to "TR", "+32" to "BE", "+48" to "PL", "+49" to "DE", "+31" to "NL")

class MainActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        enableEdgeToEdge()
        Auth.init(this)
        // Uygulama her açılışta şifre sorar: önceki oturum kapatılır
        if (Auth.lastId != null) Auth.logout()
        setContent { MaterialTheme { App(this) } }
    }
}

@Composable
fun App(a: MainActivity) {
    val stack = remember { mutableStateListOf<Scr>(if (Auth.lastId != null) Scr.Unlock else Scr.Start) }
    val scr = stack.last()
    fun go(s: Scr) { stack.add(s) }
    fun reset(s: Scr) { stack.clear(); stack.add(s) }
    fun back() { if (stack.size > 1) stack.removeAt(stack.lastIndex) else a.finish() }
    BackHandler(enabled = scr != Scr.Home) { back() }

    Box(Modifier.fillMaxSize().background(C.Bg).safeDrawingPadding()) {
        AnimatedContent(scr, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "ekran") { s ->
            when (s) {
                Scr.Start -> StartScreen(onRegister = { go(Scr.Register) }, onLogin = { go(Scr.Login) })
                Scr.Register -> RegisterScreen(::back, onPhone = { phone, name -> go(Scr.Code(phone, name, Purpose.REGISTER)) }, onEmail = { go(Scr.EmailWait(it)) })
                is Scr.Code -> CodeScreen(a, s, ::back) { reset(Scr.SetPw(s.purpose)) }
                is Scr.EmailWait -> EmailWaitScreen(s.email, ::back) { reset(Scr.SetPw(Purpose.REGISTER)) }
                is Scr.SetPw -> SetPwScreen(s.purpose) { reset(Scr.Home) }
                Scr.Login -> LoginScreen(::back, onDone = { reset(Scr.Home) }, onForgot = { go(Scr.Forgot) })
                Scr.Unlock -> UnlockScreen(onDone = { reset(Scr.Home) }, onForgot = { go(Scr.Forgot) }, onOther = { Auth.forget(); reset(Scr.Start) })
                Scr.Forgot -> ForgotScreen(::back, onPhone = { go(Scr.Code(it, "", Purpose.RESET)) }, onEmail = { go(Scr.ResetSent(it)) })
                is Scr.ResetSent -> ResetSentScreen(s.email) { reset(if (Auth.lastId != null) Scr.Unlock else Scr.Login) }
                Scr.Home -> HomeScreen(onLogout = { Auth.logout(); reset(Scr.Unlock) }, onForget = { Auth.forget(); reset(Scr.Start) }, onChangePw = { go(Scr.SetPw(Purpose.RESET)) })
            }
        }
    }
}

// ---------------- parçalar ----------------
@Composable
fun Page(back: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
        if (back != null) IconButton(back, Modifier.padding(top = 4.dp).offset(x = (-12).dp)) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Geri", tint = C.Ink) }
        else Spacer(Modifier.height(48.dp))
        content()
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun Logo() = Box(Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(C.Navy), contentAlignment = Alignment.Center) {
    Icon(Icons.Rounded.Lock, null, tint = C.Gold, modifier = Modifier.size(32.dp))
}

@Composable
fun Input(
    value: String, onChange: (String) -> Unit, label: String, kb: KeyboardType = KeyboardType.Text,
    secret: Boolean = false, leading: (@Composable () -> Unit)? = null, focus: FocusRequester? = null,
) {
    var show by remember { mutableStateOf(false) }
    Column(Modifier.padding(bottom = 14.dp)) {
        Text(label, style = T.small, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.Card).border(1.dp, C.Line, RoundedCornerShape(14.dp)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leading?.invoke()
            BasicTextField(
                value, onChange, Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 15.dp).let { m -> focus?.let { m.focusRequester(it) } ?: m },
                textStyle = T.body, singleLine = true, cursorBrush = SolidColor(C.Navy),
                keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else kb),
                visualTransformation = if (secret && !show) PasswordVisualTransformation() else VisualTransformation.None,
            )
            if (secret) IconButton({ show = !show }) { Icon(if (show) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (show) "Gizle" else "Göster", tint = C.Mute) }
        }
    }
}

@Composable
fun Primary(text: String, enabled: Boolean = true, busy: Boolean = false, onClick: () -> Unit) {
    Button(
        onClick, Modifier.fillMaxWidth().height(56.dp), enabled = enabled && !busy, shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = C.Navy, disabledContainerColor = C.Line),
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.5.dp)
        else Text(text, style = T.bodyB.copy(color = if (enabled) Color.White else C.Mute))
    }
}

@Composable
fun Link(text: String, onClick: () -> Unit) = Text(
    text, style = T.bodyB.copy(color = C.Navy), textAlign = TextAlign.Center,
    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 14.dp),
)

@Composable
fun ErrorText(e: String?) {
    if (e != null) Row(
        Modifier.fillMaxWidth().padding(bottom = 14.dp).clip(RoundedCornerShape(12.dp)).background(C.RedSoft).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.ErrorOutline, null, tint = C.Red, modifier = Modifier.size(20.dp))
        Text(e, style = T.small.copy(color = C.Red), modifier = Modifier.padding(start = 10.dp))
    }
}

/** Telefon / E-posta seçimi */
@Composable
fun ModeSwitch(email: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 18.dp).clip(RoundedCornerShape(14.dp)).background(C.Line.copy(alpha = 0.6f)).padding(4.dp)) {
        listOf(false to ("Telefon" to Icons.Rounded.PhoneAndroid), true to ("E-posta" to Icons.Rounded.AlternateEmail)).forEach { (e, x) ->
            val on = email == e
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(11.dp)).background(if (on) C.Card else Color.Transparent).clickable { onChange(e) }.padding(vertical = 11.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(x.second, null, tint = if (on) C.Navy else C.Mute, modifier = Modifier.size(18.dp))
                Text(x.first, style = T.bodyB.copy(color = if (on) C.Ink else C.Mute, fontSize = 14.sp), modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

@Composable
fun PhoneInput(cc: String, onCc: (String) -> Unit, num: String, onNum: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Input(num, { onNum(it.filter(Char::isDigit).take(12)) }, "Telefon numarası", KeyboardType.Phone, leading = {
        Box {
            Row(
                Modifier.padding(start = 6.dp).clip(RoundedCornerShape(10.dp)).clickable { open = true }.padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(cc, style = T.bodyB)
                Icon(Icons.Rounded.ArrowDropDown, "Ülke kodu", tint = C.Mute)
            }
            DropdownMenu(open, { open = false }, containerColor = C.Card) {
                COUNTRIES.forEach { (code, name) -> DropdownMenuItem({ Text("$name  $code", style = T.body) }, { onCc(code); open = false }) }
            }
        }
        Box(Modifier.width(1.dp).height(28.dp).background(C.Line))
    })
}

/** 0532… gibi yazılan numarayı +90532… yapar */
fun fullPhone(cc: String, num: String) = cc + num.trimStart('0')
fun validEmail(e: String) = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]{2,}$").matches(e.trim())

// ---------------- 1. açılış ----------------
@Composable
fun StartScreen(onRegister: () -> Unit, onLogin: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Logo()
        Spacer(Modifier.height(24.dp))
        Text("Hoş geldin", style = T.title)
        Text("Telefon numaran ya da e-posta adresinle kayıt ol. Doğrulamadan sonra kendi şifreni belirleyeceksin.", style = T.small, modifier = Modifier.padding(top = 8.dp, bottom = 36.dp))
        Primary("Kayıt ol", onClick = onRegister)
        Spacer(Modifier.height(6.dp))
        Link("Hesabım var, giriş yap", onLogin)
    }
}

// ---------------- 2. kayıt ----------------
@Composable
fun RegisterScreen(back: () -> Unit, onPhone: (String, String) -> Unit, onEmail: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var cc by remember { mutableStateOf("+90") }
    var num by remember { mutableStateOf("") }
    var mail by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val ok = name.trim().length >= 3 && (if (email) validEmail(mail) else num.trimStart('0').length >= 9)
    Page(back) {
        Text("Kayıt ol", style = T.title, modifier = Modifier.padding(bottom = 22.dp))
        ModeSwitch(email) { email = it; err = null }
        Input(name, { name = it; err = null }, "Ad soyad")
        if (email) Input(mail, { mail = it.trim(); err = null }, "E-posta adresi", KeyboardType.Email)
        else PhoneInput(cc, { cc = it }, num) { num = it; err = null }
        Text(
            if (email) "E-posta adresine bir doğrulama linki göndereceğiz." else "Bu numaraya 6 haneli bir kod göndereceğiz.",
            style = T.small, modifier = Modifier.padding(start = 4.dp, bottom = 18.dp),
        )
        ErrorText(err)
        Primary(if (email) "Doğrulama linki gönder" else "Kod gönder", ok, busy) {
            if (!email) onPhone(fullPhone(cc, num), name.trim())
            else scope.launch {
                busy = true; err = null
                try { if (Auth.registerEmail(mail, name.trim())) onEmail(mail.trim().lowercase()) else err = "Bu e-posta zaten kayıtlı. Giriş yap ya da şifremi unuttum'u kullan." }
                catch (e: Exception) { err = Auth.msg(e) }
                busy = false
            }
        }
    }
}

// ---------------- 3a. SMS kodu ----------------
@Composable
fun CodeScreen(a: MainActivity, s: Scr.Code, back: () -> Unit, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var vid by remember { mutableStateOf<String?>(null) }
    var token by remember { mutableStateOf<PhoneAuthProvider.ForceResendingToken?>(null) }
    var code by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var wait by remember { mutableIntStateOf(60) }
    var sending by remember { mutableStateOf(true) }
    val focus = remember { FocusRequester() }

    fun signIn(cred: PhoneAuthCredential) = scope.launch {
        busy = true; err = null
        try { Auth.signInPhone(cred, s.name.ifBlank { null }); onDone() } catch (e: Exception) { err = Auth.msg(e); code = "" }
        busy = false
    }
    fun send(resend: Boolean) {
        sending = true; err = null; wait = 60
        Auth.sendSms(a, s.phone, if (resend) token else null, object : Auth.PhoneCb {
            override fun sent(verificationId: String, t: PhoneAuthProvider.ForceResendingToken) { vid = verificationId; token = t; sending = false }
            override fun auto(cred: PhoneAuthCredential) { sending = false; cred.smsCode?.let { code = it }; signIn(cred) }
            override fun failed(msg: String) { sending = false; err = msg }
        })
    }
    LaunchedEffect(Unit) { send(false) }
    LaunchedEffect(wait) { if (wait > 0) { delay(1000); wait-- } }
    LaunchedEffect(vid) { if (vid != null) runCatching { focus.requestFocus() } }
    LaunchedEffect(code) { if (code.length == 6 && vid != null && !busy) signIn(Auth.credential(vid!!, code)) }

    Page(back) {
        Text("Kodu gir", style = T.title)
        Text(
            when { sending -> "${s.phone} numarasına kod gönderiliyor…"; vid == null -> "${s.phone} numarasına kod gönderilemedi."; else -> "${s.phone} numarasına gönderilen 6 haneli kodu yaz." },
            style = T.small, modifier = Modifier.padding(top = 8.dp, bottom = 24.dp),
        )
        CodeBoxes(code, { if (!busy) { code = it; err = null } }, focus)
        Spacer(Modifier.height(18.dp))
        ErrorText(err)
        Primary("Doğrula", code.length == 6 && vid != null, busy) { signIn(Auth.credential(vid!!, code)) }
        Spacer(Modifier.height(6.dp))
        if (vid == null && !sending && err != null) Link("Tekrar dene") { send(false) }
        else if (wait > 0) Text("Yeni kod $wait sn sonra istenebilir", style = T.small, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp))
        else Link("Kodu tekrar gönder") { code = ""; send(true) }
    }
}

/** 6 kutulu kod girişi: tek bir gizli alan, üstünde kutular */
@Composable
fun CodeBoxes(code: String, onChange: (String) -> Unit, focus: FocusRequester) {
    Box {
        BasicTextField(
            code, { onChange(it.filter(Char::isDigit).take(6)) }, Modifier.matchParentSize().focusRequester(focus),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), textStyle = TextStyle(color = Color.Transparent),
            cursorBrush = SolidColor(Color.Transparent), decorationBox = { }
        )
        Row(Modifier.fillMaxWidth().clickable { runCatching { focus.requestFocus() } }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(6) { i ->
                val ch = code.getOrNull(i)
                val cur = i == code.length
                Box(
                    Modifier.weight(1f).aspectRatio(0.85f).clip(RoundedCornerShape(14.dp)).background(C.Card)
                        .border(if (cur) 2.dp else 1.dp, if (cur) C.Navy else C.Line, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) { Text(ch?.toString() ?: "", style = T.title.copy(fontSize = 26.sp)) }
            }
        }
    }
}

// ---------------- 3b. e-posta linki ----------------
@Composable
fun EmailWaitScreen(email: String, back: () -> Unit, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<String?>(null) }
    // uygulamaya geri dönünce kendiliğinden kontrol et
    LaunchedEffect(Unit) {
        while (true) { delay(4000); if (runCatching { Auth.emailVerified() }.getOrDefault(false)) { onDone(); break } }
    }
    Page(back) {
        Box(Modifier.size(64.dp).clip(CircleShape).background(C.Gold.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MarkEmailUnread, null, tint = C.Navy, modifier = Modifier.size(32.dp))
        }
        Text("Mailini kontrol et", style = T.title, modifier = Modifier.padding(top = 20.dp))
        Text(
            "$email adresine bir doğrulama linki gönderdik. Linke tıkla, sonra buraya dön. Linke tıkladığında uygulama kendiliğinden şifre ekranına geçer.\n\nMail gelmediyse gereksiz (spam) klasörüne de bak.",
            style = T.small, modifier = Modifier.padding(top = 8.dp, bottom = 26.dp),
        )
        ErrorText(err)
        info?.let { Text(it, style = T.small.copy(color = C.Green), modifier = Modifier.padding(bottom = 12.dp)) }
        Primary("Linke tıkladım, devam et", busy = busy) {
            scope.launch {
                busy = true; err = null
                try { if (Auth.emailVerified()) onDone() else err = "Henüz doğrulanmamış görünüyor. Maildeki linke tıkladığından emin ol." } catch (e: Exception) { err = Auth.msg(e) }
                busy = false
            }
        }
        Spacer(Modifier.height(6.dp))
        Link("Linki tekrar gönder") {
            scope.launch { try { Auth.resendVerification(); info = "Yeni link gönderildi."; err = null } catch (e: Exception) { err = Auth.msg(e) } }
        }
    }
}

// ---------------- 4. şifre oluştur ----------------
@Composable
fun SetPwScreen(purpose: Purpose, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val rules = listOf(
        "En az 8 karakter" to (pw.length >= 8),
        "Bir harf ve bir rakam" to (pw.any(Char::isLetter) && pw.any(Char::isDigit)),
        "İki şifre aynı" to (pw.isNotEmpty() && pw == pw2),
    )
    Page(null) {
        Logo()
        Text(if (purpose == Purpose.REGISTER) "Şifreni oluştur" else "Yeni şifre", style = T.title, modifier = Modifier.padding(top = 20.dp))
        Text(
            (Auth.fb.currentUser?.displayName?.let { "Merhaba $it. " } ?: "") + "Bundan sonra uygulamayı bu şifreyle açacaksın.",
            style = T.small, modifier = Modifier.padding(top = 8.dp, bottom = 24.dp),
        )
        Input(pw, { pw = it; err = null }, "Şifre", secret = true)
        Input(pw2, { pw2 = it; err = null }, "Şifre (tekrar)", secret = true)
        rules.forEach { (t, ok) ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)) {
                Icon(if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null, tint = if (ok) C.Green else C.Line, modifier = Modifier.size(18.dp))
                Text(t, style = T.small.copy(color = if (ok) C.Ink else C.Mute), modifier = Modifier.padding(start = 8.dp))
            }
        }
        Spacer(Modifier.height(18.dp))
        ErrorText(err)
        Primary("Şifreyi kaydet", rules.all { it.second }, busy) {
            scope.launch {
                busy = true; err = null
                try { Auth.setPassword(pw); onDone() } catch (e: Exception) { err = Auth.msg(e) }
                busy = false
            }
        }
    }
}

// ---------------- giriş ----------------
@Composable
fun LoginScreen(back: () -> Unit, onDone: () -> Unit, onForgot: () -> Unit) {
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf(false) }
    var cc by remember { mutableStateOf("+90") }
    var num by remember { mutableStateOf("") }
    var mail by remember { mutableStateOf("") }
    var pw by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val ok = pw.isNotEmpty() && (if (email) validEmail(mail) else num.trimStart('0').length >= 9)
    Page(back) {
        Text("Giriş yap", style = T.title, modifier = Modifier.padding(bottom = 22.dp))
        ModeSwitch(email) { email = it; err = null }
        if (email) Input(mail, { mail = it.trim(); err = null }, "E-posta adresi", KeyboardType.Email)
        else PhoneInput(cc, { cc = it }, num) { num = it; err = null }
        Input(pw, { pw = it; err = null }, "Şifre", secret = true)
        ErrorText(err)
        Primary("Giriş yap", ok, busy) {
            scope.launch {
                busy = true; err = null
                try { Auth.login(if (email) mail else fullPhone(cc, num), pw); onDone() } catch (e: Exception) { err = Auth.msg(e) }
                busy = false
            }
        }
        Spacer(Modifier.height(6.dp))
        Link("Şifremi unuttum", onForgot)
    }
}

/** Kayıtlı kişi: sadece şifre sorulur */
@Composable
fun UnlockScreen(onDone: () -> Unit, onForgot: () -> Unit, onOther: () -> Unit) {
    val scope = rememberCoroutineScope()
    val id = Auth.lastId ?: ""
    var pw by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(300); runCatching { focus.requestFocus() } }
    fun go() = scope.launch {
        busy = true; err = null
        try { Auth.login(id, pw); onDone() } catch (e: Exception) { err = Auth.msg(e); pw = "" }
        busy = false
    }
    Page(null) {
        Logo()
        Text("Merhaba" + (Auth.lastName?.let { " ${it.substringBefore(' ')}" } ?: ""), style = T.title, modifier = Modifier.padding(top = 20.dp))
        Text("$id hesabına şifrenle gir.", style = T.small, modifier = Modifier.padding(top = 8.dp, bottom = 24.dp))
        Input(pw, { pw = it; err = null }, "Şifre", secret = true, focus = focus)
        ErrorText(err)
        Primary("Aç", pw.isNotEmpty(), busy) { go() }
        Spacer(Modifier.height(6.dp))
        Link("Şifremi unuttum", onForgot)
        Link("Başka bir hesapla gir", onOther)
    }
}

// ---------------- şifremi unuttum ----------------
@Composable
fun ForgotScreen(back: () -> Unit, onPhone: (String) -> Unit, onEmail: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val last = Auth.lastId
    var email by remember { mutableStateOf(last?.let { Auth.isEmail(it) } ?: false) }
    var cc by remember { mutableStateOf(COUNTRIES.map { it.first }.firstOrNull { last?.startsWith(it) == true } ?: "+90") }
    var num by remember { mutableStateOf(if (last != null && !Auth.isEmail(last)) last.removePrefix(cc) else "") }
    var mail by remember { mutableStateOf(if (last != null && Auth.isEmail(last)) last else "") }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val ok = if (email) validEmail(mail) else num.trimStart('0').length >= 9
    Page(back) {
        Text("Şifremi unuttum", style = T.title)
        Text("Kayıt olurken kullandığın telefonu ya da e-postayı yaz. Doğruladıktan sonra yeni şifre belirleyeceksin.", style = T.small, modifier = Modifier.padding(top = 8.dp, bottom = 22.dp))
        ModeSwitch(email) { email = it; err = null }
        if (email) Input(mail, { mail = it.trim(); err = null }, "E-posta adresi", KeyboardType.Email)
        else PhoneInput(cc, { cc = it }, num) { num = it; err = null }
        ErrorText(err)
        Primary(if (email) "Sıfırlama linki gönder" else "Kod gönder", ok, busy) {
            if (!email) onPhone(fullPhone(cc, num))
            else scope.launch {
                busy = true; err = null
                try { Auth.sendReset(mail); onEmail(mail) } catch (e: Exception) { err = Auth.msg(e) }
                busy = false
            }
        }
    }
}

@Composable
fun ResetSentScreen(email: String, onDone: () -> Unit) {
    Page(null) {
        Box(Modifier.size(64.dp).clip(CircleShape).background(C.Gold.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MarkEmailRead, null, tint = C.Navy, modifier = Modifier.size(32.dp))
        }
        Text("Mailini kontrol et", style = T.title, modifier = Modifier.padding(top = 20.dp))
        Text(
            "$email adresine şifre sıfırlama linki gönderdik (bu adresle kayıtlı bir hesap varsa). Linke tıkla, açılan sayfada yeni şifreni yaz, sonra buraya dönüp yeni şifrenle gir.",
            style = T.small, modifier = Modifier.padding(top = 8.dp, bottom = 26.dp),
        )
        Primary("Giriş ekranına dön", onClick = onDone)
    }
}

// ---------------- ana ekran ----------------
@Composable
fun HomeScreen(onLogout: () -> Unit, onForget: () -> Unit, onChangePw: () -> Unit) {
    val u = Auth.fb.currentUser
    var ask by remember { mutableStateOf(false) }
    Page(null) {
        Logo()
        Text("Hoş geldin" + (u?.displayName?.let { ", ${it.substringBefore(' ')}" } ?: ""), style = T.title, modifier = Modifier.padding(top = 20.dp))
        Text("Giriş başarılı. Uygulama burada başlıyor.", style = T.small, modifier = Modifier.padding(top = 8.dp, bottom = 24.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(C.Card).padding(18.dp)) {
            Info(Icons.Rounded.Person, "Ad soyad", u?.displayName ?: "—")
            u?.phoneNumber?.takeIf { it.isNotBlank() }?.let { Info(Icons.Rounded.PhoneAndroid, "Telefon", it) }
            u?.email?.takeIf { !it.endsWith("@tel.password.app") }?.let { Info(Icons.Rounded.AlternateEmail, "E-posta", it) }
        }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onChangePw, Modifier.weight(1f).height(52.dp), shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Rounded.Key, null, tint = C.Navy, modifier = Modifier.size(18.dp)); Text("  Şifre değiştir", style = T.bodyB.copy(color = C.Navy, fontSize = 14.sp))
            }
            OutlinedButton(onLogout, Modifier.weight(1f).height(52.dp), shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.AutoMirrored.Rounded.Logout, null, tint = C.Navy, modifier = Modifier.size(18.dp)); Text("  Kilitle", style = T.bodyB.copy(color = C.Navy, fontSize = 14.sp))
            }
        }
        Link("Bu cihazdan hesabı kaldır") { ask = true }
    }
    if (ask) AlertDialog(
        onDismissRequest = { ask = false }, containerColor = C.Card,
        title = { Text("Hesap bu cihazdan kaldırılsın mı?", style = T.bodyB) },
        text = { Text("Hesabın silinmez. Bu telefonda tekrar girmek için telefon ya da e-posta ve şifreni yazman gerekir.", style = T.body) },
        confirmButton = { TextButton({ ask = false; onForget() }) { Text("Kaldır", style = T.bodyB.copy(color = C.Red)) } },
        dismissButton = { TextButton({ ask = false }) { Text("Vazgeç", style = T.bodyB.copy(color = C.Mute)) } },
    )
}

@Composable
fun Info(icon: ImageVector, k: String, v: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
        Icon(icon, null, tint = C.Mute, modifier = Modifier.size(20.dp))
        Column(Modifier.padding(start = 12.dp)) { Text(k, style = T.small.copy(fontSize = 12.sp)); Text(v, style = T.bodyB) }
    }
}
