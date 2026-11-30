package com.viplikesub.catalog;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Sản phẩm hiển thị cho khách. Việc có bán hay không quyết định ở từng gói (PackageStatus). */
@Entity
@Table(name = "products")
public class Product {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "category_id", nullable = false)
	private Long categoryId;

	@Column(nullable = false, length = 500)
	private String name;

	@Column(length = 2000)
	private String description;

	@Column(nullable = false)
	private boolean visible = true;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	protected Product() {
	}

	public Product(Long categoryId, String name, String description, LocalDateTime createdAt) {
		this.categoryId = categoryId;
		this.name = name;
		this.description = description;
		this.createdAt = createdAt;
	}

	public void update(Long categoryId, String name, String description, boolean visible) {
		this.categoryId = categoryId;
		this.name = name;
		this.description = description;
		this.visible = visible;
	}

	public Long getId() {
		return id;
	}

	public Long getCategoryId() {
		return categoryId;
	}

	public String getName() {
		return name;
	}

	public String getDescription() {
		return description;
	}

	public boolean isVisible() {
		return visible;
	}

	public LocalDateTime getCreatedAt() {
		return createdAt;
	}
}
