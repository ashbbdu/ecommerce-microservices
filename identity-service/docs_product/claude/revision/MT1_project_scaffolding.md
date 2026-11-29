# MT1 — Project Scaffolding

> **Covers:** product-service MT1 (pom.xml + CatalogServiceApplication + .gitignore + Maven Wrapper).
> **4 concepts:** `@SpringBootApplication` meta-annotation, package-placement trap, `SpringApplication.run()` flow, Maven Wrapper.
> **Prerequisite:** basic Spring (annotations, beans, DI), basic Maven (pom.xml, mvn commands).
> **Follow-up:** MT2 (config layering: application.properties + application-dev.properties + port 8082).

---

## Part A — `@SpringBootApplication` ek meta-annotation hai

### "Meta-annotation" ka kya matlab hai?

Spring ne socha — har Spring Boot app mein developer ko **teen annotations hamesha saath lagani padti hain**. Baar-baar likhne ka jhanjhat. Isliye ek naya annotation banaya jo andar se teen annotations ko combine karta hai. Jab tumne class pe `@SpringBootApplication` likha, compile time pe Spring teeno ko apply karta hai. Isi ko bolte hain **meta-annotation**.

`@SpringBootApplication` ki source dekho (IDE mein `Ctrl+Click`):

```java
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Inherited
@SpringBootConfiguration    // = @Configuration ka specialized version
@EnableAutoConfiguration
@ComponentScan(...)
public @interface SpringBootApplication { ... }
```

Teen main annotations: `@SpringBootConfiguration` (= `@Configuration` + marker), `@EnableAutoConfiguration`, `@ComponentScan`.

---

### Annotation 1: `@Configuration`

**Kya karta hai:**
Spring ko bolta hai — "yeh class bean definitions ka source hai." Jo bhi methods tum `@Bean` se mark karoge, un method return values ko Spring **bean** banakar ApplicationContext mein register karega.

```java
@Configuration
public class MyConfig {

    @Bean
    public UserService userService() {
        return new UserService();
    }

    @Bean
    public EmailService emailService(UserService userService) {
        return new EmailService(userService);  // Spring auto-inject karega
    }
}
```

Boot time pe:
1. `MyConfig` scan hoti hai (`@Configuration` laga hai).
2. `userService()` call karke return value bean ban jaata hai.
3. `emailService(...)` ke time param `UserService` dekh ke Spring context se inject karta hai.

**Deep concept — `proxyBeanMethods`:**
`@Configuration` by default **CGLIB proxy** banata hai is class ka. Agar `emailService()` ke andar `userService()` method ko directly call karoge, tum **plain method** ko call nahi kar rahe — tum **proxy** ko call kar rahe ho. Proxy pehle check karta hai "kya ye bean context mein already hai?" Agar hai, same instance return karega. Isi wajah se **singleton guarantee** milti hai.

```java
@Bean
public EmailService emailService() {
    return new EmailService(userService());  // CGLIB proxy intercept karega → same UserService
}
```

Agar performance ke liye proxy nahi chahiye: `@Configuration(proxyBeanMethods = false)` set karo. Phir har method call nayi instance banayegi.

**Interview framing:**
> *"`@Configuration` classes CGLIB-proxied hoti hain by default. Isi wajah se `@Bean` methods ke beech inter-dependency ke liye singleton guarantee milti hai. `proxyBeanMethods = false` set karne pe proxy band ho jaata hai aur har method call independent hoti hai — faster boot, but manual DI karni padegi."*

**Spring Boot twist:** `@SpringBootApplication` mein `@SpringBootConfiguration` hai (= `@Configuration` + Boot test framework ke liye marker). Behavior same.

---

### Annotation 2: `@EnableAutoConfiguration` — **asli "magic"**

**Kya karta hai:**
"Classpath pe jo-jo libraries padi hain, un sab ke liye default beans auto-wire kar do."

**Examples:**
- `spring-boot-starter-web` classpath pe → Boot auto-detect → Tomcat start, DispatcherServlet register, Jackson JSON converter, ErrorController wire.
- `spring-boot-starter-data-jpa` add karoge → `EntityManagerFactory`, `DataSource`, `JpaTransactionManager` auto-wire.
- `spring-boot-starter-data-redis` → `RedisTemplate`, `RedisConnectionFactory` auto-wire.

**Mechanism — classpath discovery kaise hoti hai?**

Pre-Boot 2.7:
```
META-INF/spring.factories
```
Har starter jar ke andar ye file hoti thi. "Meri jar classpath pe hai toh inn auto-config classes ko load karo":
```properties
org.springframework.boot.autoconfigure.EnableAutoConfiguration=\
org.springframework.boot.autoconfigure.web.servlet.WebMvcAutoConfiguration,\
org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration,\
...
```

Boot 2.7+ (hum 3.3.5 use kar rahe):
```
META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports
```
Line-by-line auto-config class names.

**Phir kya hota hai?**
Boot in sab classes ko load karta hai. Har auto-config class pe `@Conditional*` annotations lage hote hain:

```java
@Configuration
@ConditionalOnClass(DataSource.class)          // sirf tab load jab DataSource classpath pe ho
@ConditionalOnMissingBean(DataSource.class)    // sirf tab bean banao jab user ne khud nahi banaya
@EnableConfigurationProperties(DataSourceProperties.class)
public class DataSourceAutoConfiguration { ... }
```

Toh auto-config chalega tabhi jab:
- Required classes classpath pe (`@ConditionalOnClass`)
- User ne khud wo bean nahi banaya (`@ConditionalOnMissingBean`)
- Required property set hai (`@ConditionalOnProperty`)

Yahi hai Boot ka **"sensible defaults, user can override"** philosophy.

**Interview framing:**
> *"`@EnableAutoConfiguration` classpath-scanning + conditional bean registration ka combination hai. `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` file se auto-config classes ki list milti hai. Har class pe `@ConditionalOnClass`, `@ConditionalOnMissingBean`, `@ConditionalOnProperty` lage hote hain — isi se Boot decide karta hai runtime pe konsa bean actually register karna hai. User apna custom bean define karke auto-config ko override kar sakta hai, `@ConditionalOnMissingBean` ki wajah se."*

**Interview gotcha:** "Spring Boot magic kaise kaam karta hai?"
- ❌ Galat answer: "reflection se"
- ✅ Sahi answer: "`@Enable*` annotations internally `@Import` lagate hain auto-config classes ki list ko load karne ke liye. Phir `@Conditional*` annotations se runtime pe filter karte hain."

---

### Annotation 3: `@ComponentScan`

**Kya karta hai:**
"Is class ka package aur uske saare sub-packages scan karo. Jahan bhi `@Component`/`@Service`/`@Repository`/`@Controller`/`@RestController` wali class mile, bean bana lo."

**Stereotype annotations — sab `@Component` ke specialized versions:**

| Annotation | Layer | Semantic meaning |
|---|---|---|
| `@Component` | Generic | "Yeh Spring bean hai" |
| `@Service` | Business logic | Business/domain layer |
| `@Repository` | Data access | DAO layer + **exception translation** bonus |
| `@Controller` | Web MVC | Returns view names (templates) |
| `@RestController` | REST API | `@Controller` + `@ResponseBody` → JSON return |

Basic level pe functionally **same** — sab bean ban jaate hain. Difference:
1. **Semantic clarity** — code padhne wale ko layer samajh aata hai.
2. **Exception translation** — `@Repository` pe JDBC exceptions ko Spring ke `DataAccessException` hierarchy mein convert karta hai.
3. **AOP pointcuts** — "sab `@Service` classes" jaisa target easy.

**Scan root — crucial:**
`@ComponentScan` **by default is class ke package se start karta hai**. `CatalogServiceApplication` ko `com.commerce.catalog` mein rakha → scan `com.commerce.catalog.*` sub-packages mein:

- ✅ `com.commerce.catalog.product.ProductService`
- ✅ `com.commerce.catalog.common.ErrorResponse`
- ❌ `com.commerce.other.MyService` — scan nahi karega

**Interview framing:**
> *"`@ComponentScan` stereotype annotations ko detect karke instances ko bean banata hai. Scan root is class ka package hota hai by default. `basePackages` attribute se override kar sakte ho. Convention yeh hai ki main application class ko top-level package mein rakho taaki saara code scan ho jaye."*

---

## Part B — The package-placement trap

**Yeh wo bug hai jo 90% junior Spring developers ko kam se kam ek baar bite karta hai. SDE2 interview filter.**

### Scenario

```
src/main/java/
├── com/commerce/catalog/
│   └── CatalogServiceApplication.java    ← @SpringBootApplication yahan
└── com/commerce/utils/
    └── MyHelper.java                      ← @Service laga diya
```

Code:
```java
// com.commerce.utils.MyHelper.java
package com.commerce.utils;

@Service
public class MyHelper { ... }
```

```java
// com.commerce.catalog.product.ProductController.java
package com.commerce.catalog.product;

@RestController
public class ProductController {
    @Autowired
    private MyHelper helper;   // ← fail
    ...
}
```

### Kya hoga?

App **boot ho jayega** (yahi dangerous part — koi compile error nahi, koi loud startup error nahi). Phir context creation ke time Spring exception phekta hai:

```
NoSuchBeanDefinitionException: No qualifying bean of type
'com.commerce.utils.MyHelper' available: expected at least 1 bean
```

### Kyun?

`@SpringBootApplication` ke andar jo `@ComponentScan` hai, uska default scan root is class ka package = `com.commerce.catalog`. Spring scan karega:
- ✅ `com.commerce.catalog` aur sub-packages

`com.commerce.utils` is a **sibling** — `com.commerce.catalog` ke andar nahi. Spring usko dekhta hi nahi. `MyHelper` pe `@Service` laga bhi ho — bekaar.

### Visual

```
com                           ← parent
└── commerce                  ← grand-parent
    ├── catalog               ← SCAN ROOT (CatalogServiceApplication yahan)
    │   ├── product           ← scanned ✅
    │   ├── common            ← scanned ✅
    │   └── security          ← scanned ✅
    └── utils                 ← NOT scanned ❌
        └── MyHelper.java     ← bean nahi banega
```

### Fix karne ke 3 tareeke

**Tareeka 1 (best, idiomatic):** Main application class top-level package mein rakho.
```java
// CatalogServiceApplication.java → com.commerce package mein shift
package com.commerce;   // scan root = com.commerce → saari sibling packages scan hongi
```
Yeh **Spring Boot community convention** hai. Isiliye hum `CatalogServiceApplication` ko `com.commerce.catalog` mein rakhte hain aur saara code `com.commerce.catalog.*` mein — problem hi nahi aati.

**Tareeka 2:** `basePackages` explicitly set karo.
```java
@SpringBootApplication(scanBasePackages = {"com.commerce.catalog", "com.commerce.utils"})
public class CatalogServiceApplication { ... }
```
Kaam karta hai par ugly hai.

**Tareeka 3:** Alag `@ComponentScan` lagao.
```java
@SpringBootApplication
@ComponentScan({"com.commerce.catalog", "com.commerce.utils"})
public class CatalogServiceApplication { ... }
```
**Dhyan rakho:** manual `@ComponentScan` lagate hi `@SpringBootApplication` ka built-in override ho jaata hai. Galat `basePackages` dene pe kuchh classes scan hi nahi hongi.

### Interview framing

> *"`@ComponentScan` default root ye class ka package hota hai jahan `@SpringBootApplication` laga hai. Agar koi `@Service` class us package ke bahar ho — alag sibling package mein — Spring usse scan nahi karega. App boot ho jayega, bug tabhi dikhega jab `@Autowired` field runtime pe resolve hoga aur `NoSuchBeanDefinitionException` aayega. Isliye convention yeh hai ki main application class ko top-level package mein rakho — jaise `com.commerce.catalog` — aur saare beans uske sub-packages mein hon."*

**Related interview Q:** "Third-party library ke beans auto-wire karne hain jo tumhari package hierarchy ke bahar hain?"
> Answer: "Wo library ek auto-config class provide karti hai (`META-INF/spring.factories` ya `AutoConfiguration.imports` mein registered), ya hum `@Import(ThirdPartyConfig.class)` lagate hain. `@ComponentScan` basePackages extend karna anti-pattern hai production mein."

---

## Part C — `SpringApplication.run(...)` — step-by-step

```java
public static void main(String[] args) {
    SpringApplication.run(CatalogServiceApplication.class, args);
}
```

Ek line — par iske peechhe Spring 20+ cheezein karta hai. Interview-ready sequence:

### Step 1: `SpringApplication` object create karta hai

```java
SpringApplication app = new SpringApplication(CatalogServiceApplication.class);
```

Internally decide hota hai:
- **Application type:** Servlet (Tomcat) ya Reactive (Netty)? `spring-webmvc` classpath pe → **Servlet**. `spring-webflux` hai aur `webmvc` nahi → **Reactive**. Neither → **NONE** (plain app, no HTTP server).
- **Main class:** stack trace se detect karta hai kaunsi class ne `main()` call kiya.

### Step 2: `Environment` ready karta hai

Environment = saari configuration properties ka container. Priority order (highest first):
1. Command line args (`--server.port=9090`)
2. OS environment variables
3. `application-{profile}.properties` / `.yml`
4. `application.properties` / `.yml`
5. Code defaults

Is phase mein **profile resolve karta hai** (dev, prod, test) `SPRING_PROFILES_ACTIVE` ya `--spring.profiles.active` se.

### Step 3: Banner print

Wo colorful Spring logo. Customize: `banner.txt` resources mein. Interview-irrelevant trivia.

### Step 4: `ApplicationContext` banata hai

**Sabse important step.** ApplicationContext = Spring ka **bean registry + DI container**. Servlet web app: `AnnotationConfigServletWebServerApplicationContext`.

Context creation ke andar:
1. **Bean definitions register** — `@ComponentScan` chalta hai, saari `@Service`/`@Component`/etc. classes scan hoti hain, **definitions** register hoti hain (abhi instances nahi).
2. **Auto-configuration** — `@EnableAutoConfiguration` ki wajah se `AutoConfiguration.imports` ki classes load, `@Conditional*` filters apply, matching auto-config classes se bean definitions aati hain.
3. **BeanFactoryPostProcessors chalte** — `@Value` placeholders resolve (`${jwt.secret}` → actual value), `@ConfigurationProperties` populate.
4. **Beans instantiate** — Spring definitions ko dekh ke actual objects banata hai, constructor/field injection karta hai, `@PostConstruct` methods chalata hai.
5. **BeanPostProcessors** har bean pe chalte — proxies wrap hoti (`@Transactional`, `@Async`, security proxies), AOP interceptors lagte.

**Interview gotcha — bean lifecycle:**

```
BeanDefinition registered
   ↓
BeanFactoryPostProcessor chala  (definition modify karne ka last chance)
   ↓
Instantiate (constructor call)
   ↓
Properties inject (setter, field injection)
   ↓
*Aware interfaces* chalte (BeanNameAware, ApplicationContextAware)
   ↓
BeanPostProcessor.postProcessBeforeInitialization
   ↓
@PostConstruct method chala
   ↓
InitializingBean.afterPropertiesSet() (if implemented)
   ↓
BeanPostProcessor.postProcessAfterInitialization   ← proxies yahan wrap hoti hain
   ↓
Bean READY for use
   ↓
(on shutdown): @PreDestroy, DisposableBean.destroy()
```

**SDE2 interview filter question.** Yaad rakho.

### Step 5: Embedded Tomcat start

Servlet app (hum) ke liye Boot embedded Tomcat start karta hai. Defaults:
- Port: 8080 (override: `server.port=8082`)
- Context path: `/`
- Connector thread pool: 200 threads
- DispatcherServlet mapped to `/*`

Tomcat ab incoming HTTP requests sun raha hai.

### Step 6: `ApplicationReadyEvent` publish

Boot bolta hai "main poori tarah ready hun." Agar startup-time logic hai (preload cache, verify external services), use `@EventListener(ApplicationReadyEvent.class)`.

### Step 7: Main thread **block ho jaata hai**

```java
SpringApplication.run(CatalogServiceApplication.class, args);
// yahan main thread hangs
```

**"Block" ka asli matlab:** main thread **actually terminate ho jaata hai**. Jo thing process ko alive rakhti hai woh **Tomcat ke non-daemon threads** (acceptor + worker threads) hain.

**JVM rule:** jab tak **koi bhi non-daemon thread alive** hai, JVM exit nahi karega. Tomcat threads non-daemon → process chalta rehta hai even though main thread "mar chuka."

### Step 8: Shutdown hook

Boot register karta hai ek **JVM shutdown hook**. Ctrl-C (SIGINT) ya SIGTERM pe:

1. Hook trigger
2. ApplicationContext ko gracefully close
3. Har bean pe `@PreDestroy` method
4. `DisposableBean.destroy()`
5. Tomcat threads band (ongoing requests finish hone ka chance)
6. Process exit

**Graceful shutdown.** Production mein zaroori. Property:
```properties
server.shutdown=graceful
spring.lifecycle.timeout-per-shutdown-phase=30s
```

### Interview framing (poora flow)

> *"`SpringApplication.run()` pehle `Environment` prepare karta hai (profiles + property sources resolve karke), phir `ApplicationContext` banata hai — yahan component scan hota hai, auto-configurations evaluate hoti hain `@Conditional*` ki wajah se, bean definitions register hoti hain. Phir beans instantiate hote hain apne lifecycle ke through — constructor injection, `@PostConstruct`, BeanPostProcessors jo `@Transactional`/`@Async` jaisi proxies wrap karte hain. Phir embedded Tomcat start hota hai servlet app ke case mein default port 8080 pe. Main thread terminate ho jaata hai, par Tomcat ke non-daemon threads JVM ko alive rakhte hain. Shutdown hook registered hota hai jo Ctrl-C / SIGTERM pe context close karta hai gracefully — `@PreDestroy` methods chalate hue, Tomcat connections drain karte hue."*

---

### Mila-ke diagram — Spring Boot bootstrap

```
main() called
    ↓
SpringApplication.run(Main.class, args)
    ↓
1. SpringApplication object create → app type detect (Servlet/Reactive)
    ↓
2. Environment prepare → profiles resolve → property sources merge
    ↓
3. Banner print
    ↓
4. ApplicationContext create
    ├── @ComponentScan runs           [stereotype annotations find]
    ├── @EnableAutoConfiguration runs [classpath scan + @Conditional filter]
    ├── BeanFactoryPostProcessors     [${placeholders} resolve]
    ├── Bean instantiation            [constructor injection]
    ├── BeanPostProcessors             [proxies wrap: @Transactional, @Async]
    └── @PostConstruct hooks run
    ↓
5. Embedded Tomcat starts → port 8080 bound
    ↓
6. ApplicationReadyEvent published
    ↓
7. main thread exits, Tomcat non-daemon threads keep JVM alive
    ↓
(Ctrl-C ya SIGTERM)
    ↓
8. Shutdown hook triggers → graceful close
    ├── @PreDestroy runs
    ├── Tomcat threads drain
    └── JVM exits
```

---

## Part D — Maven Wrapper (`mvnw`)

### Problem — jo wrapper solve karta hai

Socho — tumne project banaya, GitHub pe push kiya. Kal tumhara teammate `git clone` karta hai. Usko project build karna hai. Lekin:

- Tumne local mein Maven **3.9.6** install kiya hua hai
- Teammate ke paas **3.6.3** hai (purana)
- CI/CD server pe **3.8.1** hai

Teen jagah teen alag Maven versions. Possible issues:
- Puraani Maven pe nayi plugin feature kaam nahi karti
- Dependency resolution alag behave kar sakti hai
- "Mere machine pe chalta hai" wala classic bug
- Teammate ko pehle Maven install karna padega, PATH set karna padega, version match karna padega — sab friction

### Solution

Maven team ne socha — "aisa tool do jisme Maven ki version khud project ke andar lock ho, aur jisko bhi project clone kare, wo **without installing Maven** project build kar sake."

Yeh hua **Maven Wrapper** — short `mvnw`.

### Kaam kaise karta hai

Jab tum run karte ho:
```
mvn wrapper:wrapper
```

Modern Maven (3.9+) **project ke andar 3 files generate karta hai**:

```
product-service/
├── .mvn/
│   └── wrapper/
│       └── maven-wrapper.properties    ← Maven version yahan likhi hai
├── mvnw                                 ← Unix/Mac script
└── mvnw.cmd                             ← Windows batch script
```

**Note:** pehle (Maven <3.8) ek extra `maven-wrapper.jar` bhi generate hoti thi. Ab nahi — scripts on-demand jar download karti hain `~/.m2/wrapper/` cache mein. Repo clean rehta hai.

Jab teammate ya CI run karega:
```
./mvnw clean install
```

Chhota script (`mvnw`) andar se karta hai:
1. **Check**: kya `.mvn/wrapper/maven-wrapper.properties` mein configured Maven version already download ho chuki hai local cache mein (`~/.m2/wrapper/`)?
2. **Agar nahi** — URL se download karta hai specific Maven version ki zip, extract karta hai, cache karta hai.
3. **Phir** us specific version ko use karke tumhari command chalata hai.

**Matlab**: teammate ne apne machine pe Maven install hi nahi kiya — fir bhi build chal gaya, aur bilkul **wahi version** use hua jo tumne lock ki thi.

### `maven-wrapper.properties` dekho (sample)

```properties
distributionUrl=https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/3.9.6/apache-maven-3.9.6-bin.zip
wrapperUrl=https://repo.maven.apache.org/maven2/org/apache/maven/wrapper/maven-wrapper/3.2.0/maven-wrapper-3.2.0.jar
```

Yahi version pinning hai. Ye file git mein commit hoti hai → saari machines pe same Maven chalta hai.

### Benefits

1. **Version pinning** — "mere machine pe chalta hai" ka solution. Build reproducibility.
2. **Zero-install onboarding** — new dev project clone kiya, `./mvnw spring-boot:run` directly chalega. No Maven install needed.
3. **CI simplicity** — CI machine pe Maven setup script nahi likhna, bas `./mvnw` chalao.
4. **Upgrade controlled** — project owner Maven version bump kare, saari machines automatically match hongi next build pe.

### Analogy

Node ecosystem mein `package.json` mein `"engines": { "node": "20.x" }` likha hota hai. Lekin woh sirf **declaration** hai, auto-install nahi karta.

Maven wrapper **ek level upar** hai — declare bhi karta hai aur **auto-download bhi** karta hai Maven zip ko agar nahi mili. Node mein equivalent `volta` ya `fnm` wala approach hai.

Gradle ka equivalent: **Gradle Wrapper** (`gradlew`) — same concept.

### `mvn` vs `./mvnw`

| Command | Kya chalega |
|---|---|
| `mvn clean install` | Tumhare machine pe jo Maven installed hai woh |
| `./mvnw clean install` | Project ke `.mvn/wrapper/` mein lock ki hui Maven version |

**Industry convention:** production projects mein hamesha `./mvnw` use karo. Local `mvn` sirf one-off debugging ke liye.

### Interview framing

> *"Maven Wrapper (`./mvnw`) build reproducibility deta hai — Maven ki specific version project ke andar pin hoti hai `.mvn/wrapper/maven-wrapper.properties` mein. New developer ya CI agent ko Maven pre-install karne ki zarurat nahi — wrapper script khud download karke cache mein rakhta hai. Isi tarah Gradle ke paas Gradle Wrapper (`gradlew`) hai. Production repos mein hamesha wrapper check-in karte hain, aur commands wrapper-prefixed likhte hain (`./mvnw clean install`, `./gradlew build`)."*

---

## Common pitfalls (interview poochh sakte hain)

### Spring Boot bootstrap pitfalls

| Pitfall | Kya galat hota hai | Lesson |
|---|---|---|
| Main class ko deep nested package mein rakh dena | Scan root bhi deep ho jaata hai, upar ke packages scan nahi hote | Main class top-level package mein rakho |
| Multiple `@ComponentScan` lagana | Boot ka built-in override ho jaata hai, kuchh beans miss ho sakte | Avoid manual `@ComponentScan` unless necessary |
| `@Configuration(proxyBeanMethods = false)` samajh ke nahi lagana | Inter-bean method calls new instances banayengi, singleton assumption toot | proxyBeanMethods samajh ke use karo |
| `@Component` instead of `@Repository` on DAO | Exception translation nahi chalega — raw JDBC exceptions bubble up | DAOs pe always `@Repository` |
| Main class mein `@Autowired` field | Circular dependency create kar sakta boot sequence mein | Main class pure bootstrap rakho |
| Multiple `@SpringBootApplication` classes ek project mein | Bean conflicts, context initialization errors | Ek project = ek main class |

### Maven Wrapper pitfalls

| Pitfall | Kya galat hota | Fix |
|---|---|---|
| `./mvnw` chalaya aur "permission denied" aaya | Script executable nahi hai | `chmod +x mvnw` — ya `git update-index --chmod=+x mvnw` git mein save karne ke liye |
| Windows pe `./mvnw` chalaya | Unix script hai | `mvnw.cmd` use karo Windows pe |
| `.mvn/` folder `.gitignore` kar diya | Teammate ko wrapper nahi milega | `.mvn/` git mein commit karo |
| Pom mein `maven-wrapper-plugin` manually add kar diya | Conflict ya double registration | Nahi chahiye — `mvn wrapper:wrapper` khud sab handle karta hai |
| CI pe `mvn` chalate hain `./mvnw` ke jagah | CI image ka Maven version use hoga, project ka nahi — reproducibility toot | CI yaml mein `./mvnw` likho |

---

## Quick revision checklist (jab interview se pehle revise karo)

- [ ] `@SpringBootApplication` = `@Configuration` + `@EnableAutoConfiguration` + `@ComponentScan`
- [ ] `@Configuration` CGLIB-proxied by default → singleton guarantee between `@Bean` methods
- [ ] Auto-config = `AutoConfiguration.imports` + `@Conditional*` filters
- [ ] `@ComponentScan` default root = is class ka package → sibling packages scan nahi hote
- [ ] Package trap fix: main class top-level package mein rakho
- [ ] Bean lifecycle: definition → BFPP → instantiate → inject → aware → BPP-before → `@PostConstruct` → BPP-after (proxies) → ready → `@PreDestroy`
- [ ] Main thread terminate hota hai boot ke baad; Tomcat non-daemon threads JVM ko alive rakhte hain
- [ ] Graceful shutdown: `server.shutdown=graceful` + `spring.lifecycle.timeout-per-shutdown-phase`
- [ ] Maven Wrapper = version pinning + zero-install onboarding; 3 files: `.mvn/wrapper/maven-wrapper.properties`, `mvnw`, `mvnw.cmd`

---

## Source session

- Session date: 2026-11-26
- MT: product-service MT1 (project scaffolding)
- Files built: `product-service/pom.xml`, `product-service/src/main/java/com/commerce/catalog/CatalogServiceApplication.java`, `product-service/.gitignore`, `product-service/.mvn/wrapper/maven-wrapper.properties`, `product-service/mvnw`, `product-service/mvnw.cmd`
- Related MASTER_PLAN entry: Phase 1, MT1 ✅
