package com.dbu.maintenance.server.persistence;

import jakarta.persistence.*;

@Entity
@Table(name = "request_photos")
public class RequestPhotoEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    @ManyToOne(optional = false)
    public RequestEntity request;
    @Column(nullable = false)
    public String fileName;
    @Column(nullable = false)
    public String contentType;
    @Lob @Column(nullable = false, columnDefinition = "LONGBLOB")
    public byte[] data;

    protected RequestPhotoEntity() {}

    public RequestPhotoEntity(RequestEntity request, String fileName, String contentType, byte[] data) {
        this.request = request;
        this.fileName = fileName;
        this.contentType = contentType;
        this.data = data;
    }
}
