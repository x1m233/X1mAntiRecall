# Third-Party Notices

This project is a minimal port for the domestic WeChat 8.0.80 build (versionCode 3220).
It reuses the architecture and parts of the implementation of the projects below.
Their MIT license notices are reproduced here as required.

## yylsping/wechat-anti-recall

Source: https://github.com/yylsping/wechat-anti-recall (tag v1.5.0)

Used for: overall libxposed API 102 module structure, `Application.attach` arming,
revoke-handler interception, self/incoming recall classification, local system-message
notice insertion and the bounded deduplication approach. Portions of
`X1mAntiRecall.java` are adapted from its `WeChatAntiRecall.java`.

```text
MIT License

Copyright (c) 2026 yylsping

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## zilinhero/ZilinVchat

Source: https://github.com/zilinhero/ZilinVchat

Used for reference only (no source files copied): CN 3220 obfuscation mapping evidence
(revoke owner `w41.u`, storage `g9#Zb`, message `f9`) and the runtime Tinker
`ClassLoader` binding approach via `Application.attach` and `Instrumentation`.

```text
MIT License

Copyright (c) 2026 zilin

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## lovkem1/LOKK (reference only)

Source: https://github.com/lovkem1/OKK

No source files were copied. Its `okk_adaptation.json` / README were used as a cross-check
for WeChat 8.0.81 (3240) obfuscated class hints (revoke handler `o61.u`, storage `j9`,
message `i9`). All final mappings in v1.3.1 were verified directly against the official
WeChat 8.0.81 / 3240 APK dex.

## io.github.libxposed:api

Source: https://github.com/libxposed/api (Maven Central `io.github.libxposed:api:102.0.0`)

Compile-only dependency; not bundled into this repository or the release APK.
