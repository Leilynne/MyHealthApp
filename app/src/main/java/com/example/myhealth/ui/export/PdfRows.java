package com.example.myhealth.ui.export;

import java.io.IOException;
import java.util.Iterator;
import java.util.List;

/** A bounded-memory row source for PDF generation. */
public interface PdfRows<T> {
    int size();
    T next() throws IOException;
    static <T> PdfRows<T> from(List<T> rows) {
        Iterator<T> iterator = rows.iterator();
        return new PdfRows<T>() {
            @Override
            public int size() {
                return rows.size();
            }
            @Override
            public T next() {
                return iterator.next();
            }
        };
    }
}
