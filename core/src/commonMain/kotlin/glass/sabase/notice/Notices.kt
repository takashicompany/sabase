package glass.sabase.notice

/**
 * アプリが必ず見せる文言（安全の注意・SDK の表記・ライセンス）。画面はアプリが作り、中身はここから取る。
 * SABERA App SDK の利用規約が求める libopus の表記を含む。
 */
object Notices {
    /** 短い注意（一覧の上などに出す） */
    const val SAFETY_SHORT = "歩行中・運転中は使わないでください。"

    const val SAFETY =
        "歩行中・自転車や自動車の運転中は、グラスの表示を見たりアプリを操作したりしないでください。" +
            "周囲の安全を確かめ、立ち止まった状態で使ってください。"

    const val SDK =
        "このアプリは株式会社jig.jp の SABERA App SDK を使っています。SDK 本体には SABERA App SDK 利用規約が適用されます。\n" +
            "このアプリの一部は Sabera App SDK Samples（Copyright 2026 株式会社jig.jp、Apache License 2.0）をもとに作っています。"

    const val OTHER =
        "Kotlin、kotlinx.coroutines、kotlinx.serialization、Compose Multiplatform、AndroidX（Apache License 2.0）を使っています。"

    const val OPUS = """Copyright 2001-2023 Xiph.Org, Skype Limited, Octasic,
                    Jean-Marc Valin, Timothy B. Terriberry,
                    CSIRO, Gregory Maxwell, Mark Borgerding,
                    Erik de Castro Lopo, Mozilla, Amazon

Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions
are met:

- Redistributions of source code must retain the above copyright
notice, this list of conditions and the following disclaimer.

- Redistributions in binary form must reproduce the above copyright
notice, this list of conditions and the following disclaimer in the
documentation and/or other materials provided with the distribution.

- Neither the name of Internet Society, IETF or IETF Trust, nor the
names of specific contributors, may be used to endorse or promote
products derived from this software without specific prior written
permission.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
``AS IS'' AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER
OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.

Opus is subject to the royalty-free patent licenses which are
specified at:

Xiph.Org Foundation:
https://datatracker.ietf.org/ipr/1524/

Microsoft Corporation:
https://datatracker.ietf.org/ipr/1914/

Broadcom Corporation:
https://datatracker.ietf.org/ipr/1526/"""

    /** 見出しと本文。monospace は等幅で出したいもの（ライセンス本文） */
    data class Section(val title: String, val body: String, val monospace: Boolean = false)

    /** お知らせ・ライセンスの画面に並べる順 */
    val sections: List<Section> = listOf(
        Section("安全のために", SAFETY),
        Section("SABERA App SDK", SDK),
        Section("Opus (libopus) — BSD 3-Clause", OPUS, monospace = true),
        Section("その他", OTHER),
    )
}
