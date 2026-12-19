package com.x1m.wxantirecall;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.text.method.ScrollingMovementMethod;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Simple module info screen shown from LSPosed manager. No settings needed. */
public final class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        int pad = Math.round(22 * getResources().getDisplayMetrics().density);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        root.setBackgroundColor(Color.rgb(245, 245, 245));

        TextView title = new TextView(this);
        title.setText("X1m 微信防撤回");
        title.setTextSize(26);
        title.setTextColor(Color.rgb(7, 193, 96));
        title.setGravity(Gravity.CENTER_HORIZONTAL);
        root.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView body = new TextView(this);
        body.setTextSize(16);
        body.setTextColor(Color.DKGRAY);
        body.setLineSpacing(0, 1.4f);
        body.setMovementMethod(new ScrollingMovementMethod());
        body.setText(
                "版本：1.1.0（模块 versionCode 2，Tinker 运行时 ClassLoader 适配）\n\n"
                + "适配目标：微信 8.0.80（versionCode 3220，国内版 / 官网包）\n"
                + "底座：LSPosed v2.1.1，libxposed Modern API 102\n\n"
                + "作用\n"
                + "• 对方撤回消息时跳过微信的本地改写，原消息保留在原位\n"
                + "• 约 0.8 秒后在会话中插入一条本地系统提示“xxx 尝试撤回一条消息”\n"
                + "• 自己撤回的消息仍由微信原生流程处理\n"
                + "• 不联网、无后台服务、无额外权限\n\n"
                + "启用方法\n"
                + "1. 在 LSPosed 中启用本模块，作用域勾选“微信”\n"
                + "2. 强制停止微信后重新打开\n"
                + "3. 让好友撤回一条消息即可验证\n\n"
                + "排查\n"
                + "日志标签：X1mAntiRecall\n"
                + "LSPosed 管理器 → 日志，或 /data/adb/lspd/log/modules_*.log\n\n"
                + "说明：依赖微信内部混淆类，仅适用于精确版本 8.0.80 / 3220；微信升级后需要重新适配。");
        LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        bodyParams.topMargin = pad;
        root.addView(body, bodyParams);
        setContentView(root);
    }
}
