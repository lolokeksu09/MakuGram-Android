"""Private per-install Telegram API selection and server-provided delivery guidance."""
from features120 import JAVA, once

HELP="org.telegram.ventrygram.LoginHelp."


def app(src):
    marker="        // AndroidUtilities must be initialized before FileLog"
    return once(src,marker,"        "+HELP+"initialize(applicationContext);\n"+marker)


def login(src):
    margin="            int bottomMargin = 72;"
    src=once(src,margin,margin+"""
            if (activityMode == MODE_LOGIN) {
                android.view.View makuApi = org.telegram.ventrygram.LoginHelp.button(LoginActivity.this,context);
                if (makuApi != null) {
                    addView(makuApi, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 48, Gravity.CENTER_HORIZONTAL));
                    bottomMargin -= 48;
                }
            }""")
    guard="            if (getParentActivity() == null || nextPressed || isRequestingFirebaseSms) {"
    src=once(src,guard,guard.replace("isRequestingFirebaseSms)", "isRequestingFirebaseSms\n                    || (activityMode == MODE_LOGIN && "+HELP+"blocked(LoginActivity.this)))"))
    token='''                    if (BuildVars.DEBUG_VERSION) {
                        FileLog.d("login token to check " + new String(loginTokens.get(i).future_auth_token, StandardCharsets.UTF_8));
                    }
'''
    src=once(src,token,'')
    log=next(l for l in src.splitlines() if 'FileLog.d("LoginBilling found ' in l)
    src=once(src,log,log[:log.index('FileLog.d')]+'FileLog.d("LoginBilling product found");')
    sent=next(l for l in src.splitlines() if 'str = AndroidUtilities.replaceTags(LocaleController.formatString("SentAppCodeWithPhone"' in l)
    src=once(src,sent,sent+'''
                    str = android.text.TextUtils.concat(str, "\\n", org.telegram.ventrygram.LoginHelp.delivery(getConnectionsManager().isTestBackend()));''')
    for start,first in [('int reqId = ConnectionsManager.getInstance(currentAccount).sendRequest(req, (response, error)', 'SESSION_PASSWORD_NEEDED'),
                        ('        private void resendCode() {','PHONE_NUMBER_INVALID')]:
        at=src.index(start, src.index('TLMethod_auth_sendCode sendCode =') if 'reqId' in start else src.index('class LoginActivitySmsView '))
        target='                        if (error.text.contains("'+first+'")) {'
        if src.find(target,at,at+8000)<0:
            raise ValueError("Unexpected auth handler")
        idx=src.index(target,at)
        src=src[:idx]+'''                        if ("API_ID_INVALID".equals(error.text) || "API_ID_PUBLISHED_FLOOD".equals(error.text)) {
                            needShowAlert("Telegram API",org.telegram.ventrygram.LoginHelp.apiError(error.text));
                        } else '''+src[idx:].lstrip()
    return src


def apply(root):
    for path,patch in [('ui/LoginActivity.java',login),('messenger/ApplicationLoader.java',app)]:
        file=root/JAVA/path
        file.write_text(patch(file.read_text(encoding="utf-8")),encoding="utf-8")
