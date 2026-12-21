package com.dbu.maintenance.server.persistence;
import com.dbu.maintenance.domain.enums.*;
import jakarta.persistence.*;
import java.time.Instant;
@Entity @Table(name="maintenance_requests")
public class RequestEntity {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 @Column(nullable=false,unique=true) public String requestNumber;
 @Column(nullable=false) public String title;
 @Column(nullable=false,length=4000) public String description;
 @Column(nullable=false) public String category;
 @Column(nullable=false) public String building;
 public String room;
 @Enumerated(EnumType.STRING) @Column(nullable=false) public PriorityLevel priority;
 @Enumerated(EnumType.STRING) @Column(nullable=false) public RequestStatus status=RequestStatus.PENDING;
 @ManyToOne(optional=false) public UserEntity requester;
 @ManyToOne public UserEntity technician;
 @Column(length=2000) public String instructions;
 @Column(length=2000) public String rejectionReason;
 @Column(length=2000) public String reviewNote;
 @Column(nullable=false, columnDefinition="boolean not null default false") public boolean archived=false;
 public Instant createdAt=Instant.now(); public Instant updatedAt=Instant.now();
 public RequestEntity(){}
}
