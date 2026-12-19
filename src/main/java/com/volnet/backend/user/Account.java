package com.volnet.backend.user;

import jakarta.persistence.*;

import lombok.*;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
public class Account {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @org.hibernate.annotations.Nationalized private String email;
    @org.hibernate.annotations.Nationalized private String displayName;
    private String passwordHash;
    private boolean enabled = true;
    private boolean guest;
    @Version private long revision;
}
