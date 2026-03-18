/**
 * Module descriptor for the Escritura Rápida application.
 * <p>
 * Declares dependencies on {@code javafx.controls} and {@code javafx.fxml},
 * opens the controller and view packages to the JavaFX FXML loader, and
 * exports all public packages so they are visible in the generated Javadoc.
 * </p>
 */
module com.example.escriturarapida {
    requires javafx.controls;
    requires javafx.fxml;

    opens com.example.escriturarapida to javafx.fxml;
    opens com.example.escriturarapida.controller to javafx.fxml;
    opens com.example.escriturarapida.view to javafx.fxml;

    exports com.example.escriturarapida;
    exports com.example.escriturarapida.controller;
    exports com.example.escriturarapida.view;
    exports com.example.escriturarapida.model.game;
    exports com.example.escriturarapida.model.words;
    exports com.example.escriturarapida.interfaces;
}