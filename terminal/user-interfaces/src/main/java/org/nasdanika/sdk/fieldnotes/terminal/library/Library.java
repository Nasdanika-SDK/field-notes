package org.nasdanika.sdk.fieldnotes.terminal.library;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The library of a small town, in memory. It knows nothing about terminals, and every way to talk to it
 * in this note uses these few methods.
 */
public final class Library {

	// tag::library[]
	public record Book(String id, String title, String author, int year) {}

	public record Member(String id, String name) {}

	public record Loan(Book book, Member member, LocalDate due) {}

	// end::library[]

	private final LocalDate today;
	private final List<Book> books;
	private final List<Member> members;
	private final Map<Book, Loan> loans = new LinkedHashMap<>();

	public Library(LocalDate today, List<Book> books, List<Member> members) {
		this.today = today;
		this.books = List.copyOf(books);
		this.members = List.copyOf(members);
	}

	public static Library town(LocalDate today) {
		return new Library(today,
				List.of(
						new Book("alice", "Alice's Adventures in Wonderland", "Lewis Carroll", 1865),
						new Book("moby", "Moby-Dick", "Herman Melville", 1851),
						new Book("origin", "On the Origin of Species", "Charles Darwin", 1859),
						new Book("walden", "Walden", "Henry David Thoreau", 1854),
						new Book("worlds", "The War of the Worlds", "H. G. Wells", 1898)),
				List.of(
						new Member("ada", "Ada Marsh"),
						new Member("ben", "Ben Ortiz"),
						new Member("chloe", "Chloe Park")));
	}

	public List<Book> books() {
		return books;
	}

	public List<Member> members() {
		return members;
	}

	public Optional<Book> book(String id) {
		return books.stream().filter(book -> book.id().equals(id)).findFirst();
	}

	public Optional<Member> member(String id) {
		return members.stream().filter(member -> member.id().equals(id)).findFirst();
	}

	public Optional<Loan> loan(Book book) {
		return Optional.ofNullable(loans.get(book));
	}

	// tag::library[]
	/** Lends a book, if it is on the shelf. */
	public Optional<Loan> lend(Book book, Member member, int weeks) {
		if (loans.containsKey(book)) {
			return Optional.empty();
		}
		Loan loan = new Loan(book, member, today.plusWeeks(weeks));
		loans.put(book, loan);
		return Optional.of(loan);
	}
	// end::library[]

	/** Takes a book back, if it was out. */
	public boolean takeBack(Book book) {
		return loans.remove(book) != null;
	}

}
