package com.skala.helpdesk.repository;

import com.skala.helpdesk.repository.entity.Product;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductRepository extends JpaRepository<Product, String> {
}
