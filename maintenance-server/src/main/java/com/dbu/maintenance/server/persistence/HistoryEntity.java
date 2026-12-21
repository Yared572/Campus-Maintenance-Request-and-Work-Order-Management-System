package com.dbu.maintenance.server.persistence;
import com.dbu.maintenance.domain.enums.RequestStatus;
import jakarta.persistence.*;
import java.time.Instant;
@Entity @Table(name="request_history")
public class HistoryEntity {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 @ManyToOne(optional=false) public RequestEntity request;
 @ManyToOne(optional=false) public UserEntity actor;
 @Enumerated(EnumType.STRING) public RequestStatus status;
 @Column(length=2000) public String note;
 public Instant createdAt=Instant.now();
 protected HistoryEntity(){}
 public HistoryEntity(RequestEntity r,UserEntity a,RequestStatus s,String n){request=r;actor=a;status=s;note=n;}
}
