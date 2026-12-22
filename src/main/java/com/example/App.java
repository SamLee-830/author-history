package com.example;

import java.io.IOException;
import java.util.List;
import java.util.Scanner;

/**
 * Hello world!
 *
 */
public class App 
{
    public static void main( String[] args )
    {
        AuthorService service = new AuthorService();

        try (Scanner scanner = new Scanner(System.in)) {
            System.out.print("Enter author name : ");
            String author = scanner.nextLine();

            List<String> history = service.getAuthorHistory(author);

            System.out.println("\nAuthor: " + author);
            System.out.println("Total history items: "+ history.size());
            System.out.println("-------------------------");

            if(history.isEmpty()) {
                System.out.println("No history found.");
            } else {
                for (String item : history) {
                    System.out.println(item);
                }
            }
        } catch (IOException e) {
            System.err.println("API request failed : " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("Reuqest was interruped.");
        }

    }
}
