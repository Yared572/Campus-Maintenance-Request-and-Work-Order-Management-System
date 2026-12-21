package com.dbu.maintenance.server.persistence;
import com.dbu.maintenance.domain.enums.UserRole;
import com.dbu.maintenance.domain.enums.TechnicianAvailability;
import jakarta.persistence.*;
import java.util.HashSet;
import java.util.Set;
@Entity @Table(name="users", uniqueConstraints=@UniqueConstraint(name="uk_users_university_id",columnNames="university_id"))
public class UserEntity {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 @Column(nullable=false,unique=true) public String username;
 @Column(name="email",unique=true) private String legacyContact;
 @Column(nullable=false) public String passwordHash;
 @Column(nullable=false) public String fullName;
 @Column(name="university_id",length=10) public String universityId;
 @Enumerated(EnumType.STRING) @Column(nullable=false) public UserRole role;
 @ElementCollection(fetch=FetchType.EAGER)
 @CollectionTable(name="technician_skills",joinColumns=@JoinColumn(name="user_id"))
 @Column(name="skill",nullable=false)
 public Set<String> technicianSkills=new HashSet<>();
 @Enumerated(EnumType.STRING)
 public TechnicianAvailability availability=TechnicianAvailability.AVAILABLE;
 public boolean active=true;
 protected UserEntity(){}
 public UserEntity(String username,String passwordHash,String fullName,UserRole role){this.username=username;this.passwordHash=passwordHash;this.fullName=fullName;this.role=role;}
}
