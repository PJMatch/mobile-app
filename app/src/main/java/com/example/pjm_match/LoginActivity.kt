package com.example.pjm_match

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.pjm_match.ui.Palette
import com.example.pjm_match.ui.icon

class LoginActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()

        // Zapisana sesja: od razu do aplikacji. Wygasły access token odnawia się refresh tokenem.
        if (Session.isLoggedIn(this)) {
            openMain()
            return
        }

        val scrollView = ScrollView(this).apply {
            setBackgroundColor(Palette.background)
            isFillViewport = true
        }

        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(48, 80, 48, 64)
        }

        val titleTextView = TextView(this).apply {
            text = "PJMatch"
            textSize = 32f
            setTextColor(Palette.primary)
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
        }

        val subtitleTextView = TextView(this).apply {
            text = "Poznaj język migowy od podstaw"
            textSize = 15f
            setTextColor(Palette.textSecondary)
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 48)
        }

        val emailLabelTextView = TextView(this).apply {
            text = "Login"
            textSize = 14f
            setTextColor(Palette.text)
            setTypeface(null, android.graphics.Typeface.BOLD)
        }

        val inputDrawable = GradientDrawable().apply {
            setColor(Palette.surface)
            setStroke(2, Palette.border)
            cornerRadius = 32f
        }

        val emailContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = inputDrawable
            setPadding(32, 16, 32, 16)
        }

        val emailIconView = icon(Icons.navUser, Palette.textSecondary).apply {
            imageTintList = ColorStateList.valueOf(Palette.textSecondary)
        }

        val standardTypeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)

        val emailEditText = EditText(this).apply {
            hint = "Wpisz swój login"
            setHintTextColor(Palette.textMuted)
            setTextColor(Palette.text)
            textSize = 15f
            typeface = standardTypeface
            background = null
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = 20
            }
        }

        emailContainer.addView(emailIconView)
        emailContainer.addView(emailEditText)

        val passwordLabelTextView = TextView(this).apply {
            text = "Hasło"
            textSize = 14f
            setTextColor(Palette.text)
            setTypeface(null, android.graphics.Typeface.BOLD)
        }

        val passwordContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = inputDrawable.constantState?.newDrawable() as GradientDrawable
            setPadding(32, 16, 32, 16)
        }

        val passwordIconView = icon(Icons.loginLock, Palette.textSecondary).apply {
            imageTintList = ColorStateList.valueOf(Palette.textSecondary)
        }

        val passwordEditText = EditText(this).apply {
            hint = "Wpisz hasło"
            setHintTextColor(Palette.textMuted)
            setTextColor(Palette.text)
            textSize = 15f
            background = null
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            typeface = standardTypeface
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = 20
                marginEnd = 16
            }
        }

        val eyeToggleView = icon(Icons.loginEye, Palette.textSecondary).apply {
            imageTintList = ColorStateList.valueOf(Palette.textSecondary)
            setOnClickListener {
                val currentSelection = passwordEditText.selectionEnd
                if ((passwordEditText.inputType and android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD) == android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD) {
                    passwordEditText.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                    spec = Icons.loginEye
                } else {
                    passwordEditText.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    spec = Icons.loginEyeOff
                }
                imageTintList = ColorStateList.valueOf(Palette.textSecondary)
                passwordEditText.typeface = standardTypeface
                passwordEditText.setSelection(currentSelection)
            }
        }

        passwordContainer.addView(passwordIconView)
        passwordContainer.addView(passwordEditText)
        passwordContainer.addView(eyeToggleView)

        val forgotPasswordTextView = TextView(this).apply {
            text = "Nie pamiętasz hasła?"
            textSize = 14f
            setTextColor(Palette.primary)
            gravity = Gravity.END
            setTypeface(null, android.graphics.Typeface.BOLD)
        }

        val primaryButtonDrawable = GradientDrawable().apply {
            setColor(Palette.primary)
            cornerRadius = 32f
        }

        val loginButton = Button(this).apply {
            text = "Zaloguj się"
            textSize = 16f
            setTextColor(Palette.onPrimary)
            background = primaryButtonDrawable
            setPadding(32, 36, 32, 36)
        }
        loginButton.setOnClickListener {
            val username = emailEditText.text.toString().trim()
            val password = passwordEditText.text.toString()

            if (username.isEmpty() || password.isEmpty()) {
                toast("Wpisz login i hasło")
                return@setOnClickListener
            }
            loginButton.isEnabled = false
            loginButton.text = "Logowanie…"
            AuthApi.login(this, username, password) { result ->
                if (isFinishing || isDestroyed) return@login
                loginButton.isEnabled = true
                loginButton.text = "Zaloguj się"
                when (result) {
                    is ApiResult.Success -> openMain()
                    is ApiResult.Failure -> toast(AuthApi.message(result, AuthApi.Action.LOGIN), long = true)
                }
            }
        }

        val registerPromptTextView = TextView(this).apply {
            text = "Pierwszy raz z PJMatch?"
            textSize = 14f
            setTextColor(Palette.textSecondary)
            gravity = Gravity.CENTER
            setPadding(0, 36, 0, 16)
        }

        val secondaryButtonDrawable = GradientDrawable().apply {
            setColor(Palette.tint)
            cornerRadius = 32f
        }

        val registerButton = Button(this).apply {
            text = "Załóż konto"
            textSize = 16f
            setTextColor(Palette.primary)
            background = secondaryButtonDrawable
            setPadding(32, 36, 32, 36)
            setOnClickListener {
                startActivity(Intent(this@LoginActivity, RegisterActivity::class.java))
            }
        }

        rootLayout.addView(titleTextView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        rootLayout.addView(subtitleTextView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        rootLayout.addView(emailLabelTextView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = 8 })

        rootLayout.addView(emailContainer, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = 24 })

        rootLayout.addView(passwordLabelTextView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = 8 })

        rootLayout.addView(passwordContainer, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = 12 })

        rootLayout.addView(forgotPasswordTextView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = 36 })

        rootLayout.addView(loginButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = 8 })

        rootLayout.addView(registerPromptTextView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        rootLayout.addView(registerButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        // Tylko w buildach debug: wejście do aplikacji bez serwera i bez logowania.
        if (BuildConfig.DEBUG) {
            val debugSkipButton = Button(this).apply {
                text = "Pomiń logowanie (DEBUG)"
                textSize = 14f
                setTextColor(Palette.accent)
                background = GradientDrawable().apply {
                    setColor(Palette.accentTint)
                    setStroke(2, Palette.accent)
                    cornerRadius = 32f
                }
                setPadding(32, 28, 32, 28)
                setOnClickListener { openMain() }
            }
            rootLayout.addView(debugSkipButton, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 24 })
        }

        scrollView.addView(rootLayout, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.MATCH_PARENT
        ))

        setContentView(scrollView)
    }

    private fun openMain() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
