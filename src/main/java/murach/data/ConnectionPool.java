package murach.data;

import java.net.URI;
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
    private boolean postgres;

    private ConnectionPool() {
        String envUrl = System.getenv("DB_URL");
        String envUser = System.getenv("DB_USER");
        String envPass = System.getenv("DB_PASSWORD");
        String renderDbUrl = System.getenv("DATABASE_URL");

        if (envUrl != null && !envUrl.isBlank()) {
            this.fallbackUrl = envUrl.trim();
            this.fallbackUser = envUser != null ? envUser : "";
            this.fallbackPassword = envPass != null ? envPass : "";
            this.postgres = this.fallbackUrl.toLowerCase().contains("postgresql");
            this.activeMode = this.postgres ? "PostgreSQL (DB_URL)" : "ENV";
            loadDriverIfPostgres(this.postgres);
            initSchemaQuietly();
            return;
        }

        // Support Render's native DATABASE_URL: postgres(ql)://user:pass@host[:port]/db
        if (renderDbUrl != null && !renderDbUrl.isBlank()) {
            try {
                URI uri = new URI(renderDbUrl.trim());
                String userInfo = uri.getUserInfo();
                String user = "";
                String pass = "";
                if (userInfo != null && userInfo.contains(":")) {
                    String[] parts = userInfo.split(":", 2);
                    user = parts[0];
                    pass = parts[1];
                }
                int port = uri.getPort() > 0 ? uri.getPort() : 5432;
                String query = uri.getQuery() != null ? "?" + uri.getQuery() : "";
                this.fallbackUrl = "jdbc:postgresql://" + uri.getHost() + ":" + port + uri.getPath() + query;
                this.fallbackUser = user;
                this.fallbackPassword = pass;
                this.postgres = true;
                this.activeMode = "PostgreSQL (Render DATABASE_URL)";
                loadDriverIfPostgres(true);
                initSchemaQuietly();
                return;
            } catch (Exception e) {
                System.out.println("Invalid DATABASE_URL: " + e.getMessage());
            }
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
                        this.postgres = testConn.getMetaData().getDatabaseProductName().toLowerCase().contains("postgres");
                        this.activeMode = "JNDI Pool";
                        ensureSchema(testConn);
                        return;
                    }
                }
            }
        } catch (NamingException | SQLException e) {
            System.out.println("JNDI jdbc/murach unavailable, using embedded H2 MySQL-mode fallback: " + e.getMessage());
        }

        // Embedded H2 in MySQL mode fallback
        this.fallbackUrl = "jdbc:h2:mem:murach;MODE=MySQL;NON_KEYWORDS=USER;DATABASE_TO_LOWER=FALSE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1";
        this.fallbackUser = "sa";
        this.fallbackPassword = "";
        this.postgres = false;
        this.activeMode = "H2 Embedded (MySQL mode)";
        try {
            Class.forName("org.h2.Driver");
        } catch (ClassNotFoundException e) {
            System.out.println(e);
        }
        initSchemaQuietly();
    }

    private void loadDriverIfPostgres(boolean isPg) {
        if (isPg) {
            try {
                Class.forName("org.postgresql.Driver");
            } catch (ClassNotFoundException e) {
                System.out.println(e);
            }
        }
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

    public boolean isPostgres() {
        return postgres;
    }

    public String getUserTable() {
        return postgres ? "\"User\"" : "User";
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
        String userTbl = getUserTable();
        String idCol = postgres
                ? "UserID SERIAL PRIMARY KEY"
                : "UserID INT NOT NULL AUTO_INCREMENT, PRIMARY KEY (UserID)";
        String prodIdCol = postgres
                ? "ProductID SERIAL PRIMARY KEY"
                : "ProductID INT NOT NULL AUTO_INCREMENT, PRIMARY KEY (ProductID)";

        try (Statement st = c.createStatement()) {
            if (postgres) {
                st.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS \"User\" ("
                    + idCol + ", "
                    + "Email VARCHAR(100) NOT NULL UNIQUE, "
                    + "FirstName VARCHAR(50) NOT NULL, "
                    + "LastName VARCHAR(50) NOT NULL)"
                );
            } else {
                st.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS User ("
                    + "UserID INT NOT NULL AUTO_INCREMENT, "
                    + "Email VARCHAR(100) NOT NULL UNIQUE, "
                    + "FirstName VARCHAR(50) NOT NULL, "
                    + "LastName VARCHAR(50) NOT NULL, "
                    + "PRIMARY KEY (UserID))"
                );
            }

            try (ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM " + userTbl)) {
                if (rs.next() && rs.getInt(1) == 0) {
                    st.executeUpdate("INSERT INTO " + userTbl + " (Email, FirstName, LastName) VALUES ('jsmith@gmail.com', 'John', 'Smith')");
                    st.executeUpdate("INSERT INTO " + userTbl + " (Email, FirstName, LastName) VALUES ('andi@murach.com', 'Andrea', 'Steelman')");
                    st.executeUpdate("INSERT INTO " + userTbl + " (Email, FirstName, LastName) VALUES ('joelmurach@yahoo.com', 'Joel', 'Murach')");
                }
            }

            if (postgres) {
                st.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS Product ("
                    + prodIdCol + ", "
                    + "ProductCode VARCHAR(10) NOT NULL UNIQUE, "
                    + "ProductDescription VARCHAR(150) NOT NULL, "
                    + "ProductPrice NUMERIC(7,2) NOT NULL)"
                );
            } else {
                st.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS Product ("
                    + "ProductID INT NOT NULL AUTO_INCREMENT, "
                    + "ProductCode VARCHAR(10) NOT NULL UNIQUE, "
                    + "ProductDescription VARCHAR(150) NOT NULL, "
                    + "ProductPrice DECIMAL(7,2) NOT NULL, "
                    + "PRIMARY KEY (ProductID))"
                );
            }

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
