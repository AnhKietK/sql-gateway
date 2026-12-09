package murach.data;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import javax.naming.InitialContext;
import javax.naming.NamingException;
import javax.sql.DataSource;

public class ConnectionPool {

    private static ConnectionPool pool = null;
    private static DataSource dataSource = null;

    private String fallbackUrl;
    private String fallbackUser;
    private String fallbackPassword;
    private String activeMode;

    private ConnectionPool() {
        String envUrl = System.getenv("DB_URL");
        String envUser = System.getenv("DB_USER");
        String envPass = System.getenv("DB_PASSWORD");

        if (envUrl != null && !envUrl.isBlank()) {
            this.fallbackUrl = envUrl.trim();
            this.fallbackUser = envUser != null ? envUser : "";
            this.fallbackPassword = envPass != null ? envPass : "";
            this.activeMode = "ENV";
            initSchemaQuietly();
            return;
        }

        // Try Tomcat JNDI Resource (META-INF/context.xml -> jdbc/murach)
        try {
            InitialContext ic = new InitialContext();
            DataSource ds = (DataSource) ic.lookup("java:/comp/env/jdbc/murach");
            if (ds != null) {
                try (Connection testConn = ds.getConnection()) {
                    if (testConn != null && !testConn.isClosed()) {
                        dataSource = ds;
                        this.fallbackUrl = null;
                        this.fallbackUser = null;
                        this.fallbackPassword = null;
                        this.activeMode = "MySQL (JNDI Pool)";
                        ensureSchema(testConn);
                        return;
                    }
                }
            }
        } catch (NamingException | SQLException e) {
            System.out.println("JNDI jdbc/murach unavailable, using embedded H2 MySQL-mode fallback: " + e.getMessage());
        }

        // Embedded H2 in MySQL mode so the app runs immediately in IntelliJ, JUnit, and Render Docker
        this.fallbackUrl = "jdbc:h2:mem:murach;MODE=MySQL;NON_KEYWORDS=USER;DATABASE_TO_LOWER=FALSE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1";
        this.fallbackUser = "sa";
        this.fallbackPassword = "";
        this.activeMode = "H2 Embedded (MySQL mode)";
        try {
            Class.forName("org.h2.Driver");
        } catch (ClassNotFoundException e) {
            System.out.println(e);
        }
        initSchemaQuietly();
    }

    public static synchronized ConnectionPool getInstance() {
        if (pool == null) {
            pool = new ConnectionPool();
        }
        return pool;
    }

    public Connection getConnection() {
        try {
            if (dataSource != null) {
                return dataSource.getConnection();
            }
            return DriverManager.getConnection(fallbackUrl, fallbackUser, fallbackPassword);
        } catch (SQLException e) {
            System.out.println(e);
            return null;
        }
    }

    public void freeConnection(Connection c) {
        try {
            if (c != null) {
                c.close();
            }
        } catch (SQLException e) {
            System.out.println(e);
        }
    }

    public String getActiveMode() {
        return activeMode;
    }

    private void initSchemaQuietly() {
        try (Connection c = getConnection()) {
            if (c != null) {
                ensureSchema(c);
            }
        } catch (SQLException e) {
            System.out.println(e);
        }
    }

    private void ensureSchema(Connection c) throws SQLException {
        try (Statement st = c.createStatement()) {
            st.executeUpdate(
                "CREATE TABLE IF NOT EXISTS User ("
                + "UserID INT NOT NULL AUTO_INCREMENT, "
                + "Email VARCHAR(100) NOT NULL UNIQUE, "
                + "FirstName VARCHAR(50) NOT NULL, "
                + "LastName VARCHAR(50) NOT NULL, "
                + "PRIMARY KEY (UserID))"
            );

            try (ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM User")) {
                if (rs.next() && rs.getInt(1) == 0) {
                    st.executeUpdate("INSERT INTO User (Email, FirstName, LastName) VALUES ('jsmith@gmail.com', 'John', 'Smith')");
                    st.executeUpdate("INSERT INTO User (Email, FirstName, LastName) VALUES ('andi@murach.com', 'Andrea', 'Steelman')");
                    st.executeUpdate("INSERT INTO User (Email, FirstName, LastName) VALUES ('joelmurach@yahoo.com', 'Joel', 'Murach')");
                }
            }

            st.executeUpdate(
                "CREATE TABLE IF NOT EXISTS Product ("
                + "ProductID INT NOT NULL AUTO_INCREMENT, "
                + "ProductCode VARCHAR(10) NOT NULL UNIQUE, "
                + "ProductDescription VARCHAR(150) NOT NULL, "
                + "ProductPrice DECIMAL(7,2) NOT NULL, "
                + "PRIMARY KEY (ProductID))"
            );

            try (ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM Product")) {
                if (rs.next() && rs.getInt(1) == 0) {
                    st.executeUpdate("INSERT INTO Product (ProductCode, ProductDescription, ProductPrice) VALUES ('8601', '86 (the band) - True Life Songs and Pictures', 14.95)");
                    st.executeUpdate("INSERT INTO Product (ProductCode, ProductDescription, ProductPrice) VALUES ('pf01', 'Paddlefoot - The First CD', 12.95)");
                    st.executeUpdate("INSERT INTO Product (ProductCode, ProductDescription, ProductPrice) VALUES ('pf02', 'Paddlefoot - The Second CD', 14.95)");
                    st.executeUpdate("INSERT INTO Product (ProductCode, ProductDescription, ProductPrice) VALUES ('jr01', 'Joe Rut - Genuine Wood Grained Finish', 14.95)");
                }
            }
        }
    }
}
