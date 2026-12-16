<#import "template.ftl" as layout>
<#import "field.ftl" as field>
<#import "buttons.ftl" as buttons>
<#import "social-providers.ftl" as identityProviders>
<#import "passkeys.ftl" as passkeys>
<@layout.registrationLayout displayMessage=!messagesPerField.existsError('username','password') displayInfo=true; section>
<!-- template: login.ftl -->

    <#if section = "header">
        ${msg("loginAccountTitle")}
    <#elseif section = "form">
        <div id="kc-form">
          <div id="kc-form-wrapper">
            <#if realm.password>
                <form id="kc-form-login" class="${properties.kcFormClass!}" onsubmit="login.disabled = true; return true;" action="${url.loginAction}" method="post" novalidate="novalidate">
                    <#if !usernameHidden??>
                        <#assign label>
                            <#if !realm.loginWithEmailAllowed>${msg("username")}<#elseif !realm.registrationEmailAsUsername>${msg("usernameOrEmail")}<#else>${msg("email")}</#if>
                        </#assign>
                        <@field.input name="username" label=label error=kcSanitize(messagesPerField.getFirstError('username','password'))?no_esc
                            autofocus=true autocomplete="${(enableWebAuthnConditionalUI?has_content)?then('username webauthn', 'username')}" value=login.username!'' />
                        <@field.password name="password" label=msg("password") error="" forgotPassword=realm.resetPasswordAllowed autofocus=usernameHidden?? autocomplete="current-password">
                            <#if realm.rememberMe && !usernameHidden??>
                                <@field.checkbox name="rememberMe" label=msg("rememberMe") value=login.rememberMe?? />
                            </#if>
                        </@field.password>
                    <#else>
                        <@field.password name="password" label=msg("password") forgotPassword=realm.resetPasswordAllowed autofocus=usernameHidden?? autocomplete="current-password">
                            <#if realm.rememberMe && !usernameHidden??>
                                <@field.checkbox name="rememberMe" label=msg("rememberMe") value=login.rememberMe?? />
                            </#if>
                        </@field.password>
                    </#if>

                    <input type="hidden" id="id-hidden-input" name="credentialId" <#if auth.selectedCredential?has_content>value="${auth.selectedCredential}"</#if>/>
                    <@buttons.loginButton />
                </form>
            </#if>
            </div>
        </div>
        <@passkeys.conditionalUIData />
    <#elseif section = "socialProviders" >
        <#if realm.password && social.providers?? && social.providers?has_content>
            <@identityProviders.show social=social/>
        </#if>
    <#elseif section = "info" >
        <div id="kc-registration-container">
            <div id="kc-registration">
                <span>Chưa có tài khoản? <a id="nha-register" href="http://localhost:4200/register">Đăng ký</a></span>
            </div>
        </div>
        <div id="nha-demo">
            <p class="nha-demo-title">Tài khoản dùng thử (bấm để điền sẵn)</p>
            <div class="nha-demo-list">
                <button type="button" class="nha-demo-btn" data-u="benhnhan" data-p="Hoa.Le#2026"><strong>Bệnh nhân</strong><span>benhnhan</span></button>
                <button type="button" class="nha-demo-btn" data-u="letan" data-p="Le.Tan#2026"><strong>Lễ tân</strong><span>letan</span></button>
                <button type="button" class="nha-demo-btn" data-u="bs.an" data-p="Bs.An#2026"><strong>Bác sĩ</strong><span>bs.an</span></button>
                <button type="button" class="nha-demo-btn" data-u="admin" data-p="Quan.Tri#2026"><strong>Quản trị</strong><span>admin</span></button>
            </div>
        </div>
        <script>
            document.querySelectorAll('.nha-demo-btn').forEach(function (b) {
                b.addEventListener('click', function () {
                    var u = document.getElementById('username');
                    var p = document.getElementById('password');
                    if (u && p) { u.value = b.dataset.u; p.value = b.dataset.p; p.focus(); }
                });
            });
        </script>
    </#if>

</@layout.registrationLayout>
