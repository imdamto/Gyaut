package com.gyaut.app.common;

import android.text.Editable;
import android.widget.EditText;

public final class Texts {

    // 입력창 글자 (비어 있으면 "")
    public static String of(EditText editText) {
        Editable text = editText.getText();
        return text == null ? "" : text.toString();
    }

    private Texts() {}
}
