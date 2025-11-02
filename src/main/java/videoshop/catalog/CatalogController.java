/*
 * Copyright 2013-2020 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package videoshop.catalog;

import videoshop.catalog.Disc.DiscType;

import java.time.LocalDateTime;
import java.util.Optional;

import javax.validation.Valid;
import javax.validation.constraints.NotEmpty;

import org.hibernate.validator.constraints.Range;
import org.salespointframework.catalog.ProductIdentifier;
import org.salespointframework.inventory.InventoryItem;
import org.salespointframework.inventory.UniqueInventory;
import org.salespointframework.inventory.UniqueInventoryItem;
import org.salespointframework.quantity.Quantity;
import org.salespointframework.time.BusinessTime;
import org.salespointframework.useraccount.Role;
import org.salespointframework.useraccount.UserAccount;
import org.salespointframework.useraccount.web.LoggedIn;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.Errors;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
class CatalogController {

	private static final Quantity NONE = Quantity.of(0);

	private final VideoCatalog catalog;
	private final UniqueInventory<UniqueInventoryItem> inventory;
	private final BusinessTime businessTime;

	CatalogController(VideoCatalog videoCatalog, UniqueInventory<UniqueInventoryItem> inventory,
			BusinessTime businessTime) {

		this.catalog = videoCatalog;
		this.inventory = inventory;
		this.businessTime = businessTime;
	}

	@GetMapping("/dvds")
	String dvdCatalog(Model model) {

		model.addAttribute("catalog", catalog.findByType(DiscType.DVD));
		model.addAttribute("title", "catalog.dvd.title");

		return "catalog";
	}

	@GetMapping("/blurays")
	String blurayCatalog(Model model) {

		model.addAttribute("catalog", catalog.findByType(DiscType.BLURAY));
		model.addAttribute("title", "catalog.bluray.title");

		return "catalog";
	}

	// (｡◕‿◕｡)
	// Befindet sich die angesurfte Url in der Form /foo/5 statt /foo?bar=5 so muss man @PathVariable benutzen
	// Lektüre: http://spring.io/blog/2009/03/08/rest-in-spring-3-mvc/
	@GetMapping("/disc/{disc}")
	String detail(@PathVariable Disc disc, Model model, CommentAndRating form, @LoggedIn Optional<UserAccount> userAccount) {

		var quantity = inventory.findByProductIdentifier(disc.getId()) //
				.map(InventoryItem::getQuantity) //
				.orElse(NONE);

		model.addAttribute("disc", disc);
		model.addAttribute("quantity", quantity);
		model.addAttribute("orderable", quantity.isGreaterThan(NONE));

		boolean isBoss = userAccount.isPresent() && userAccount.get().hasRole(Role.of("BOSS"));
		model.addAttribute("isBOSS", isBoss);

		return "detail";
	}


	//GetMaping um Editform zu füllen
	@GetMapping("/edit/{id}")
	public String editDisc(@PathVariable ProductIdentifier id, Model model, @LoggedIn UserAccount userAccount) {
		if (userAccount == null || !userAccount.hasRole(Role.of("BOSS"))) {
			return "redirect:/catalog";
		}


		Disc disc = catalog.findById(id).orElseThrow(() -> new IllegalArgumentException("Invalid dic ID: " + id));
		Quantity quantity = inventory.findByProductIdentifier(disc.getId()).map(InventoryItem::getQuantity).orElse(Quantity.of(0));
		model.addAttribute("disc", disc);
		model.addAttribute("quantity", quantity);

		return "edit";
	}
	//PostMapping um neue Werte zu speichern
	@PostMapping("/edit/{id}")
	public String updateDisc(@PathVariable ProductIdentifier id,
							 @RequestParam("name") String name,
							 @RequestParam("genre") String genre,	
							 @RequestParam("price") String priceString,
							 @RequestParam("quantity") int newQuantity,
							 @LoggedIn UserAccount userAccount) {

		if (userAccount == null || !userAccount.hasRole(Role.of("BOSS"))) {
			return "redirect:/catalog";
		}

		Disc disc = catalog.findById(id).orElseThrow(() -> new IllegalArgumentException("Invalid disc ID: " + id));

		disc.setName(name);
		disc.setGenre(genre);
		disc.setPrice(org.javamoney.moneta.Money.of(new java.math.BigDecimal(priceString), "EUR"));

		catalog.save(disc);

		inventory.findByProductIdentifier(disc.getId()).ifPresent(item -> {
			Quantity cur = item.getQuantity();
			Quantity des = Quantity.of(newQuantity);

			if (des.isGreaterThan(cur)) {
				Quantity diff = des.subtract(cur);
				item.increaseQuantity(diff);
			} else if (des.isLessThan(cur)) {
				Quantity diff = cur.subtract(des);
				item.decreaseQuantity(diff);
			}
			
			inventory.save(item);
		});

		return "redirect:/disc/" + id.getIdentifier();
	}










	@PostMapping("/disc/{disc}/comments")
	public String comment(@PathVariable Disc disc, @Valid CommentAndRating form, Errors errors) {
		if (errors.hasErrors()) {
			return "detail";
		}

		disc.addComment(form.toComment(businessTime.getTime()));
		catalog.save(disc);

		return "redirect:/disc/" + disc.getId();
	}

	/**
	 * Describes the payload to be expected to add a comment.
	 *
	 * @author Oliver Gierke
	 */
	interface CommentAndRating {

		@NotEmpty
		String getComment();

		@Range(min = 1, max = 5)
		Integer getRating();

		default Comment toComment(LocalDateTime time) {
			return new Comment(getComment(), getRating(), time);
		}
	}
}
