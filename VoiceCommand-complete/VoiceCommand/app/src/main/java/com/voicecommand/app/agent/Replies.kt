package com.voicecommand.app.agent

import com.voicecommand.app.core.AppLanguage
import com.voicecommand.app.llm.LlmError

/** Spoken answers follow the language of the command, not the phone's display language. */
object Replies {

    private fun pick(language: AppLanguage, en: String, ru: String, ar: String) = when (language) {
        AppLanguage.ENGLISH -> en
        AppLanguage.RUSSIAN -> ru
        AppLanguage.ARABIC -> ar
    }

    fun done(l: AppLanguage) = pick(l, "Done", "Готово", "تم")

    fun declined(l: AppLanguage) = pick(l, "Cancelled", "Отменено", "تم الإلغاء")

    fun changed(l: AppLanguage) = pick(
        l, "The screen changed, so I stopped", "Экран изменился, поэтому я остановился", "تغيرت الشاشة فتوقفت",
    )

    fun failed(l: AppLanguage) = pick(l, "That did not work", "Не получилось", "لم ينجح ذلك")

    fun serviceOff(l: AppLanguage) = pick(
        l, "Turn on screen control in accessibility settings",
        "Включите управление экраном в специальных возможностях", "فعّل التحكم بالشاشة من إعدادات إمكانية الوصول",
    )

    fun notFound(l: AppLanguage, name: String) =
        pick(l, "I cannot find $name", "Не нахожу: $name", "لا أجد $name")

    fun noInput(l: AppLanguage) =
        pick(l, "There is no text field here", "Здесь нет поля для ввода", "لا يوجد حقل نص هنا")

    fun empty(l: AppLanguage) =
        pick(l, "I see no readable text", "Не вижу текста на экране", "لا أرى نصًا مقروءًا")

    fun unknown(l: AppLanguage) = pick(
        l, "I cannot do that yet. Try: open, tap, type, scroll, or read screen",
        "Пока не умею. Попробуйте: открой, нажми, напиши, прокрути или прочитай экран",
        "لا أستطيع ذلك بعد. جرّب: افتح، اضغط، اكتب، مرر، أو اقرأ الشاشة",
    )

    fun result(result: ActionResult, l: AppLanguage): String = when (result) {
        ActionResult.Done -> done(l)
        ActionResult.Declined -> declined(l)
        ActionResult.ScreenChanged -> changed(l)
        ActionResult.Failed -> failed(l)
        ActionResult.ServiceOff -> serviceOff(l)
        is ActionResult.Blocked -> blocked(l, result.reason)
    }

    fun needNetwork(l: AppLanguage) = pick(
        l, "That needs an internet connection", "Для этого нужен интернет", "يحتاج ذلك إلى اتصال بالإنترنت",
    )

    fun needKey(l: AppLanguage) =
        pick(l, "Add your free AI key in the app first", "Сначала добавьте бесплатный ключ ИИ в приложении", "أضف مفتاح الذكاء الاصطناعي المجاني في التطبيق أولًا")

    fun gaveUp(l: AppLanguage) = pick(
        l, "I could not finish that, so I stopped", "Не получилось довести до конца, я остановился", "لم أتمكن من إكمال ذلك فتوقفت",
    )

    fun model(error: LlmError, l: AppLanguage) = when (error) {
        LlmError.BAD_KEY -> pick(l, "The AI key was rejected", "Ключ ИИ отклонён", "تم رفض مفتاح الذكاء الاصطناعي")
        LlmError.RATE_LIMIT -> pick(l, "The free AI limit is reached. Try again later", "Достигнут бесплатный лимит. Попробуйте позже", "بلغت حد الاستخدام المجاني. حاول لاحقًا")
        LlmError.MODEL_MISSING -> pick(l, "That AI model is not available. Change it in settings", "Эта модель недоступна. Смените её в настройках", "هذا النموذج غير متاح. غيّره من الإعدادات")
        LlmError.NETWORK -> pick(l, "I could not reach the AI service", "Не удалось связаться с сервисом ИИ", "تعذر الاتصال بخدمة الذكاء الاصطناعي")
        LlmError.REFUSED -> pick(l, "The AI service declined that request", "Сервис ИИ отклонил запрос", "رفضت خدمة الذكاء الاصطناعي الطلب")
        LlmError.BAD_RESPONSE -> pick(l, "The AI service sent an unusable answer", "Сервис ИИ прислал непонятный ответ", "أرسلت خدمة الذكاء الاصطناعي ردًا غير صالح")
    }

    fun routineDone(l: AppLanguage, name: String) =
        pick(l, "$name: done", "$name: готово", "$name: تم")

    fun routineStopped(l: AppLanguage, step: Int, reason: String) = pick(
        l, "Stopped at step $step. $reason", "Остановился на шаге $step. $reason", "توقفت عند الخطوة $step. $reason",
    )

    fun routineBroken(l: AppLanguage, name: String) = pick(
        l, "The routine $name has a mistake", "В сценарии $name есть ошибка", "يوجد خطأ في الروتين $name",
    )

    fun smsPermission(l: AppLanguage) =
        pick(l, "Allow SMS permission first", "Сначала разрешите отправку SMS", "اسمح بإذن الرسائل القصيرة أولًا")

    fun smsFailed(l: AppLanguage) =
        pick(l, "The message could not be sent", "Не удалось отправить сообщение", "تعذر إرسال الرسالة")

    fun wifiUnchanged(l: AppLanguage) =
        pick(l, "Wi-Fi was not changed", "Wi-Fi не переключён", "لم يتغير الواي فاي")

    fun blocked(l: AppLanguage, reason: BlockReason) = when (reason) {
        BlockReason.SENSITIVE_APP -> pick(
            l, "I do not touch banking or password apps", "Я не работаю с банковскими приложениями и паролями",
            "لا أتعامل مع تطبيقات البنوك أو كلمات المرور",
        )
        BlockReason.OWN_APP -> pick(
            l, "I do not control my own screen", "Своим экраном я не управляю", "لا أتحكم بشاشتي الخاصة",
        )
        BlockReason.SYSTEM_GUARD -> pick(
            l, "Installing and permissions are yours to approve", "Установку и разрешения подтверждаете только вы",
            "التثبيت والأذونات بموافقتك أنت فقط",
        )
        BlockReason.PASSWORD_FIELD ->
            pick(l, "I do not type passwords", "Я не ввожу пароли", "لا أكتب كلمات المرور")
        BlockReason.PAYMENT_FORM -> pick(
            l, "This looks like a payment form, so I stopped", "Это похоже на платёжную форму, я остановился",
            "يبدو هذا نموذج دفع فتوقفت",
        )
        BlockReason.CRITICAL_SETTING -> pick(
            l, "This is a critical setting, please do it yourself", "Это критичная настройка, сделайте это сами",
            "هذا إعداد حساس، نفّذه بنفسك",
        )
        BlockReason.DEVICE_LOCKED ->
            pick(l, "Unlock your phone first", "Сначала разблокируйте телефон", "افتح قفل الهاتف أولًا")
    }
}
