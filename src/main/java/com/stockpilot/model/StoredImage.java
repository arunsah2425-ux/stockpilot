package com.stockpilot.model;

import jakarta.persistence.*;

/**
 * Table: stored_images — uploaded product/profile photos saved inside the
 * database itself, so they survive free-hosting restarts (Render wipes the
 * local uploads/ folder, but the online MySQL database stays).
 */
@Entity
@Table(name = "stored_images")
public class StoredImage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String contentType; // e.g. image/jpeg

    /** The photo bytes (uploads are capped at 5 MB). */
    @Lob
    @Column(nullable = false, length = 5 * 1024 * 1024)
    private byte[] data;

    public StoredImage() { }

    public StoredImage(String contentType, byte[] data) {
        this.contentType = contentType;
        this.data = data;
    }

    public Long getId() { return id; }
    public String getContentType() { return contentType; }
    public byte[] getData() { return data; }
}
