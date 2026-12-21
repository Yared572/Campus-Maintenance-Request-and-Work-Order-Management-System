package com.dbu.maintenance.server.persistence;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name="notifications")
public class NotificationEntity {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY)
    public Long id;
    @ManyToOne(optional=false)
    public UserEntity recipient;
    @ManyToOne
    public RequestEntity request;
    @Column(nullable=false,length=160)
    public String title;
    @Column(nullable=false,length=2000)
    public String message;
    @Column(nullable=false)
    public Instant createdAt=Instant.now();
    public Instant readAt;
    public Instant deletedAt;

    protected NotificationEntity() {}

    public NotificationEntity(UserEntity recipient, RequestEntity request, String title, String message) {
        this.recipient=recipient;
        this.request=request;
        this.title=title;
        this.message=message;
    }
}
