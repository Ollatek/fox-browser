package com.ollatek.foxbrowser

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal object FoxAuth {
    const val base = "https://yhqlbdpgdadapdqvcohp.supabase.co"
    const val key = "sb_publishable_F70KK0D8ieZ9vW6soqEKQw_r1_hYyCq"
    const val redirect = "foxbrowser://login-callback"
    fun call(path:String, body:JSONObject?=null, token:String?=null):JSONObject {
        val c=URL("$base/auth/v1/$path").openConnection() as HttpURLConnection
        c.requestMethod="POST"; c.connectTimeout=15000; c.readTimeout=15000
        c.setRequestProperty("apikey",key); c.setRequestProperty("Accept","application/json")
        if(token!=null)c.setRequestProperty("Authorization","Bearer $token")
        if(body!=null){c.doOutput=true;c.setRequestProperty("Content-Type","application/json");c.outputStream.use{it.write(body.toString().toByteArray())}}
        try {
            val status=c.responseCode
            val raw=(if(status in 200..299)c.inputStream else c.errorStream)?.bufferedReader()?.use{it.readText()}.orEmpty()
            val result=if(raw.isBlank())JSONObject() else JSONObject(raw)
            if(status !in 200..299)throw IllegalStateException(result.optString("msg",result.optString("message",result.optString("error_description","Request failed ($status)"))))
            return result
        } finally { c.disconnect() }
    }
    private fun pkce(context:Context):String {
        val bytes=ByteArray(64).also{SecureRandom().nextBytes(it)}
        val verifier=Base64.encodeToString(bytes,Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        val challenge=Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()),Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        Vault(context).saveVerifier(verifier)
        return challenge
    }
    fun signup(context:Context,email:String,password:String,displayName:String):JSONObject {
        val challenge=pkce(context)
        val path="signup?redirect_to=${Uri.encode(redirect)}&code_challenge=$challenge&code_challenge_method=s256"
        return call(path,JSONObject().put("email",email).put("password",password).put("data",JSONObject().put("display_name",displayName)))
    }
    fun google(context:Context):String {
        val challenge=pkce(context)
        return "$base/auth/v1/authorize?provider=google&redirect_to=${Uri.encode(redirect)}&code_challenge=$challenge&code_challenge_method=s256"
    }
    fun exchange(context:Context,code:String) {
        val verifier=Vault(context).verifier() ?: error("Sign-in expired. Please try again.")
        Vault(context).save(call("token?grant_type=pkce",JSONObject().put("auth_code",code).put("code_verifier",verifier)))
    }
    fun refresh(context:Context):JSONObject? {
        val v=Vault(context); val saved=v.read() ?: return null
        if(saved.optLong("expires_at")>System.currentTimeMillis()+60000)return saved
        return try { v.save(call("token?grant_type=refresh_token",JSONObject().put("refresh_token",saved.optString("refresh_token"))));v.read() }
        catch(_:Exception){v.clear();null}
    }
}
internal class Vault(context:Context) {
    private val p=context.getSharedPreferences("fox_secure_auth",Context.MODE_PRIVATE)
    private val alias="fox_auth_aes_v1"
    private fun key():SecretKey {
        val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        (ks.getKey(alias,null) as? SecretKey)?.let{return it}
        val gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        return gen.generateKey()
    }
    private fun write(o:JSONObject){val c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());p.edit().putString("iv",Base64.encodeToString(c.iv,Base64.NO_WRAP)).putString("blob",Base64.encodeToString(c.doFinal(o.toString().toByteArray()),Base64.NO_WRAP)).apply()}
    fun read():JSONObject?=try{val c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,Base64.decode(p.getString("iv",""),Base64.NO_WRAP)));JSONObject(String(c.doFinal(Base64.decode(p.getString("blob",""),Base64.NO_WRAP))))}catch(_:Exception){null}
    fun save(o:JSONObject){val x=read()?:JSONObject();val u=o.optJSONObject("user");x.put("access_token",o.optString("access_token")).put("refresh_token",o.optString("refresh_token")).put("expires_at",System.currentTimeMillis()+o.optLong("expires_in",3600)*1000).put("email",u?.optString("email")?:x.optString("email")).put("user_id",u?.optString("id")?:x.optString("user_id")).put("user_metadata",u?.optJSONObject("user_metadata")?:x.optJSONObject("user_metadata")?:JSONObject()).remove("verifier");write(x)}
    fun saveVerifier(v:String){write((read()?:JSONObject()).put("verifier",v))}
    fun verifier()=read()?.optString("verifier")?.takeIf{it.isNotBlank()}
    fun clear(){p.edit().clear().apply()}
}

class FoxAccountActivity:ComponentActivity(){
    private val pool=Executors.newSingleThreadExecutor()
    private val navy=0xFF0D1727.toInt();private val orange=0xFFF56937.toInt()
    private lateinit var panel:LinearLayout;private lateinit var status:TextView
    private lateinit var name:EditText;private lateinit var email:EditText;private lateinit var password:EditText
    private var signup=false
    private lateinit var resendButton:Button
    private val mainHandler=Handler(Looper.getMainLooper())
    private var resendSeconds=0
    private val resendTicker=object:Runnable{override fun run(){if(resendSeconds>0){resendSeconds--;updateResendButton();if(resendSeconds>0)mainHandler.postDelayed(this,1000)}else updateResendButton()}}
    override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);window.statusBarColor=navy;window.navigationBarColor=navy;if(!callback(intent)){render();checkSession()}}
    override fun onNewIntent(i:Intent){super.onNewIntent(i);setIntent(i);callback(i)}
    private fun callback(i:Intent):Boolean{
        val u=i.data?:return false
        if(u.scheme!="foxbrowser"||u.host!="login-callback")return false
        val code=u.getQueryParameter("code")
        if(code.isNullOrBlank()){render();status.text=u.getQueryParameter("error_description")?: "Account confirmation could not be completed. Please try signing in again.";return true}
        render();status.text="Completing Fox account sign-in…"
        pool.execute{try{FoxAuth.exchange(this,code);runOnUiThread{signedIn()}}catch(e:Exception){runOnUiThread{status.text=e.message?: "Account confirmation failed. Please try again."}}}
        return true
    }
    private fun render(){
        val root=LinearLayout(this).apply{orientation=1;setBackgroundColor(0xFFF3F6FA.toInt())}
        val head=LinearLayout(this).apply{gravity=Gravity.CENTER_VERTICAL;setPadding(dp(16),dp(12),dp(16),dp(14));setBackgroundColor(navy)}
        head.addView(TextView(this).apply{text="‹";textSize=30f;setTextColor(Color.WHITE);setOnClickListener{finish()}},LinearLayout.LayoutParams(dp(42),dp(44)))
        head.addView(TextView(this).apply{text="Fox account";textSize=20f;setTypeface(null,Typeface.BOLD);setTextColor(Color.WHITE)})
        root.addView(head)
        val scroll=ScrollView(this);panel=LinearLayout(this).apply{orientation=1;setPadding(dp(22),dp(25),dp(22),dp(28))}
        panel.addView(TextView(this).apply{text="One Fox account. Your devices in sync.";textSize=22f;setTypeface(null,Typeface.BOLD);setTextColor(0xFF17263B.toInt())})
        panel.addView(TextView(this).apply{text="Sign in to prepare Fox Browser for secure cross-device tab group synchronisation.";textSize=13f;setTextColor(0xFF8290A2.toInt());setPadding(0,dp(8),0,dp(18))})
        status=TextView(this).apply{textSize=12f;setTextColor(orange);setPadding(0,0,0,dp(10))};panel.addView(status)
        name=field("Your name");name.visibility=View.GONE;email=field("Email address");email.inputType=android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS or android.text.InputType.TYPE_CLASS_TEXT
        password=field("Password");password.inputType=129
        panel.addView(name);panel.addView(email);panel.addView(password)
        val primary=Button(this).apply{text="Sign in";setTextColor(Color.WHITE);setBackgroundColor(orange);setOnClickListener{submit()}}
        panel.addView(primary,lp(12))
        resendButton=Button(this).apply{text="Resend confirmation email";visibility=View.GONE;isEnabled=false;setOnClickListener{resendConfirmation()}}
        panel.addView(resendButton,lp(4))
        panel.addView(TextView(this).apply{text="New to Fox? Create an account";gravity=Gravity.CENTER;setTextColor(navy);setPadding(0,dp(16),0,dp(16));setOnClickListener{signup=!signup;name.visibility=if(signup)View.VISIBLE else View.GONE;primary.text=if(signup)"Create account" else "Sign in";(this as TextView).text=if(signup)"Already registered? Sign in" else "New to Fox? Create an account";status.text=""}})
        panel.addView(TextView(this).apply{text="OR";gravity=Gravity.CENTER;textSize=11f;setTextColor(0xFF8290A2.toInt());setPadding(0,dp(5),0,dp(10))})
        panel.addView(Button(this).apply{text="Continue with Google";setOnClickListener{try{startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(FoxAuth.google(this@FoxAccountActivity))))}catch(e:Exception){status.text=e.message}}})
        panel.addView(TextView(this).apply{text="Account sessions are encrypted on this device. Google sign-in requires the Google provider and redirect URL to be configured in Supabase.";textSize=11f;setTextColor(0xFF8290A2.toInt());setPadding(0,dp(16),0,0)})
        scroll.addView(panel);root.addView(scroll);setContentView(root)
    }
    private fun field(h:String)=EditText(this).apply{hint=h;setSingleLine(true);textSize=14f;setPadding(dp(13),dp(12),dp(13),dp(12));background=android.graphics.drawable.GradientDrawable().apply{setColor(Color.WHITE);cornerRadius=dp(12).toFloat();setStroke(dp(1),0xFFE1E7EF.toInt())};layoutParams=lp(bottom=10)}
    private fun submit(){
        val e=email.text.toString().trim();val pw=password.text.toString();val n=name.text.toString().trim()
        if(!android.util.Patterns.EMAIL_ADDRESS.matcher(e).matches()){status.text="Enter a valid email address.";return}
        if(pw.length<8){status.text="Password must contain at least 8 characters.";return}
        if(signup&&n.length<2){status.text="Enter your name.";return}
        status.text=if(signup)"Creating account…" else "Signing in…"
        pool.execute{try{
            val result=if(signup)FoxAuth.signup(this,e,pw,n) else FoxAuth.call("token?grant_type=password",JSONObject().put("email",e).put("password",pw))
            if(result.has("access_token"))Vault(this).save(result)
            runOnUiThread{if(result.has("access_token"))signedIn() else {status.text="We’ve requested a confirmation email for $e. Delivery may take a little time. Check your Inbox, Spam and Promotions folders. Open the link on this device and choose Fox Browser to finish setting up your account.";resendButton.visibility=View.VISIBLE;startResendCooldown(60)}}
        }catch(x:Exception){runOnUiThread{status.text=x.message?: "Could not complete sign-in."}}}
    }
    private fun resendConfirmation(){\n        val e=email.text.toString().trim()\n        if(!android.util.Patterns.EMAIL_ADDRESS.matcher(e).matches()){status.text="Enter the email address you used to create your account.";return}\n        resendButton.isEnabled=false;resendButton.text="Sending…";status.text="Requesting another confirmation email…"\n        pool.execute{try{FoxAuth.call("resend?type=signup&redirect_to=${Uri.encode(FoxAuth.redirect)}",JSONObject().put("type","signup").put("email",e));runOnUiThread{status.text="A new confirmation email has been requested. Check your Inbox, Spam and Promotions folders.";startResendCooldown(60)}}catch(x:Exception){runOnUiThread{status.text=x.message?:"Could not request another email. Please try again.";resendButton.isEnabled=true;resendButton.text="Resend confirmation email"}}}\n    }\n    private fun startResendCooldown(seconds:Int){resendSeconds=seconds;mainHandler.removeCallbacks(resendTicker);updateResendButton();mainHandler.postDelayed(resendTicker,1000)}\n    private fun updateResendButton(){if(!::resendButton.isInitialized)return;resendButton.isEnabled=resendSeconds==0;resendButton.text=if(resendSeconds>0)"Resend available in ${resendSeconds}s" else "Resend confirmation email"}\n    override fun onDestroy(){mainHandler.removeCallbacks(resendTicker);pool.shutdown();super.onDestroy()}\n    private fun checkSession(){status.text="Checking account…";pool.execute{val s=FoxAuth.refresh(this);runOnUiThread{if(s!=null)signedIn()else status.text="Sign in or create a Fox account to get started."}}}
    private fun signedIn(){
        val s=Vault(this).read();panel.removeAllViews()
        val meta=s?.optJSONObject("user_metadata") ?: JSONObject()
        val displayName=meta.optString("full_name",meta.optString("name",meta.optString("display_name","Fox user"))).ifBlank{"Fox user"}
        val avatarUrl=meta.optString("avatar_url",meta.optString("picture",""))
        panel.addView(TextView(this).apply{text="Your Fox account";textSize=23f;setTypeface(null,Typeface.BOLD);setTextColor(0xFF17263B.toInt())})
        val accountRow=LinearLayout(this).apply{orientation=0;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(14),dp(14),dp(14),dp(14));background=GradientDrawable().apply{setColor(Color.WHITE);cornerRadius=dp(16).toFloat();setStroke(dp(1),0xFFE1E7EF.toInt())}}
        val avatar=ImageView(this).apply{scaleType=ImageView.ScaleType.CENTER_CROP;background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(orange)};clipToOutline=true}
        accountRow.addView(avatar,LinearLayout.LayoutParams(dp(58),dp(58)))
        val details=LinearLayout(this).apply{orientation=1;setPadding(dp(13),0,0,0)}
        details.addView(TextView(this).apply{text=displayName;textSize=16f;setTypeface(null,Typeface.BOLD);setTextColor(0xFF17263B.toInt())})
        details.addView(TextView(this).apply{text=s?.optString("email").orEmpty();textSize=13f;setTextColor(0xFF8290A2.toInt());setPadding(0,dp(4),0,0)})
        accountRow.addView(details,LinearLayout.LayoutParams(0,-2,1f))
        panel.addView(accountRow,lp(16,18))
        if(avatarUrl.startsWith("https://")) pool.execute { try {
            val conn=URL(avatarUrl).openConnection() as HttpURLConnection
            conn.connectTimeout=10000;conn.readTimeout=10000
            val bitmap=conn.inputStream.use{BitmapFactory.decodeStream(it)};conn.disconnect()
            if(bitmap!=null)runOnUiThread{avatar.setImageBitmap(bitmap)}
        } catch(_:Exception){} }
        panel.addView(TextView(this).apply{text="";textSize=13f;setTextColor(0xFF8290A2.toInt())})
        panel.addView(TextView(this).apply{text="You're signed in. Your Fox account is ready to save and restore tab groups across your signed-in devices.";textSize=13f;setTextColor(0xFF8290A2.toInt())})
        panel.addView(Button(this).apply{text="Sign out";setOnClickListener{val t=Vault(this@FoxAccountActivity).read()?.optString("access_token");pool.execute{try{if(!t.isNullOrBlank())FoxAuth.call("logout",token=t)}catch(_:Exception){};Vault(this@FoxAccountActivity).clear();runOnUiThread{render();status.text="Signed out."}}}},lp(22))
    }
    private fun lp(top:Int=0,bottom:Int=0)=LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(top);bottomMargin=dp(bottom)}
    private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
}