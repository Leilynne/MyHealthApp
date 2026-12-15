package com.example.myhealth.ui.export;

import java.io.IOException;

interface ExportRows<T> extends PdfRows<T> {
    void prepare() throws IOException;
    void verifyComplete() throws IOException;
    void cancel();
}
