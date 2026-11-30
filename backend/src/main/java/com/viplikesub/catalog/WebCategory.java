package com.viplikesub.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "web_categories")
public class WebCategory {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 50)
	private String platform;

	@Column(nullable = false, length = 200)
	private String name;

	@Column(name = "sort_order", nullable = false)
	private int sortOrder;

	@Column(nullable = false)
	private boolean visible = true;

	protected WebCategory() {
	}

	public WebCategory(String platform, String name, int sortOrder, boolean visible) {
		this.platform = platform;
		this.name = name;
		this.sortOrder = sortOrder;
		this.visible = visible;
	}

	public void update(String platform, String name, int sortOrder, boolean visible) {
		this.platform = platform;
		this.name = name;
		this.sortOrder = sortOrder;
		this.visible = visible;
	}

	public Long getId() {
		return id;
	}

	public String getPlatform() {
		return platform;
	}

	public String getName() {
		return name;
	}

	public int getSortOrder() {
		return sortOrder;
	}

	public boolean isVisible() {
		return visible;
	}
}
