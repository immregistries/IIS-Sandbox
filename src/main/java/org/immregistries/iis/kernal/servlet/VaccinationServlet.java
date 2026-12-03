package org.immregistries.iis.kernal.servlet;

import java.io.IOException;
import java.io.PrintWriter;
import java.text.SimpleDateFormat;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.commons.lang3.StringUtils;
import org.hibernate.Query;
import org.hibernate.Session;
import org.immregistries.codebase.client.CodeMap;
import org.immregistries.codebase.client.generated.Code;
import org.immregistries.codebase.client.reference.CodesetType;
import org.immregistries.iis.kernal.logic.CodeMapManager;
import org.immregistries.iis.kernal.model.LoincIdentifier;
import org.immregistries.iis.kernal.model.MessageReceived;
import org.immregistries.iis.kernal.model.ObservationReported;
import org.immregistries.iis.kernal.model.OrgAccess;
import org.immregistries.iis.kernal.model.PatientReported;
import org.immregistries.iis.kernal.model.VaccinationReported;

@SuppressWarnings("serial")
public class VaccinationServlet extends PatientServlet {

  public static final String PARAM_ACTION = "action";

  public static final String PARAM_VACCINATION_REPORTED_ID = "vaccinationReportedId";


  @Override
  protected void doPost(HttpServletRequest req, HttpServletResponse resp)
      throws ServletException, IOException {
    doGet(req, resp);
  }

  @Override
  protected void doGet(HttpServletRequest req, HttpServletResponse resp)
      throws ServletException, IOException {

    HttpSession session = req.getSession(true);
    OrgAccess orgAccess = (OrgAccess) session.getAttribute("orgAccess");
    if (orgAccess == null) {
      RequestDispatcher dispatcher = req.getRequestDispatcher("home");
      dispatcher.forward(req, resp);
      return;
    }

    resp.setContentType("text/html");
    PrintWriter out = new PrintWriter(resp.getOutputStream());
    Session dataSession = PopServlet.getDataSession();
    try {
      VaccinationReported vaccinationReported =
          (VaccinationReported) dataSession.get(VaccinationReported.class,
              Integer.parseInt(req.getParameter(PARAM_VACCINATION_REPORTED_ID)));

      String action = req.getParameter(PARAM_ACTION);
      if (action != null) {
      }

      HomeServlet.doHeader(out, session);

      out.println("    <h2>" + Html.escape(orgAccess.getOrg().getOrganizationName()) + "</h2>");
      PatientReported patientReportedSelected = vaccinationReported.getPatientReported();

      {
        printPatient(out, patientReportedSelected);
        SimpleDateFormat sdfDate = new SimpleDateFormat("MM/dd/yyyy");
        out.println("  <div class=\"w3-container\">");
        out.println("<h4>Vaccination</h4>");
        {
          CodeMap codeMap = CodeMapManager.getCodeMap();
          out.println(
              "<table class=\"w3-table w3-bordered w3-striped w3-border test w3-hoverable\">");
          out.println("  <tr class=\"w3-green\">");
          out.println("    <th>Vaccine</th>");
          out.println("    <th>Admin Date</th>");
          out.println("    <th>Manufacturer</th>");
          out.println("    <th>Lot Number</th>");
          out.println("    <th>Information</th>");
          out.println("    <th>Action</th>");
          out.println("  </tr>");
          out.println("  <tbody>");
          {
            out.println("  <tr>");
            out.println("    <td>");
            if (!StringUtils.isEmpty(vaccinationReported.getVaccineCvxCode())) {
              Code cvxCode = codeMap.getCodeForCodeset(CodesetType.VACCINATION_CVX_CODE,
                  vaccinationReported.getVaccineCvxCode());
              if (cvxCode == null) {
                out.println("Unknown CVX (" + Html.escape(vaccinationReported.getVaccineCvxCode()) + ")");
              } else {
                out.println(
                    Html.escape(cvxCode.getLabel()) + " (" + Html.escape(vaccinationReported.getVaccineCvxCode()) + ")");
              }
            }
            out.println("    </td>");
            out.println("    <td>");
            if (vaccinationReported.getAdministeredDate() == null) {
              out.println("null");
            } else {
              out.println(sdfDate.format(vaccinationReported.getAdministeredDate()));
            }
            out.println("    </td>");
            out.println("    <td>");
            if (!StringUtils.isEmpty(vaccinationReported.getVaccineMvxCode())) {
              Code mvxCode = codeMap.getCodeForCodeset(CodesetType.VACCINATION_MANUFACTURER_CODE,
                  vaccinationReported.getVaccineMvxCode());
              if (mvxCode == null) {
                out.print("Unknown MVX");
              } else {
                out.print(Html.escape(mvxCode.getLabel()));
              }
              out.println(" (" + Html.escape(vaccinationReported.getVaccineMvxCode()) + ")");
            }
            out.println("    </td>");
            out.println("    <td>" + Html.escape(vaccinationReported.getLotnumber()) + "</td>");
            out.println("    <td>");
            if (!StringUtils.isEmpty(vaccinationReported.getInformationSource())) {
              Code informationCode =
                  codeMap.getCodeForCodeset(CodesetType.VACCINATION_INFORMATION_SOURCE,
                      vaccinationReported.getInformationSource());
              if (informationCode != null) {
                out.print(Html.escape(informationCode.getLabel()));
                out.println(" (" + Html.escape(vaccinationReported.getInformationSource()) + ")");
              }
            }
            out.println("    </td>");
            out.println("    <td>");
            if (!StringUtils.isEmpty(vaccinationReported.getActionCode())) {
              Code actionCode = codeMap.getCodeForCodeset(CodesetType.VACCINATION_ACTION_CODE,
                  vaccinationReported.getActionCode());
              if (actionCode != null) {
                out.print(Html.escape(actionCode.getLabel()));
                out.println(" (" + Html.escape(vaccinationReported.getActionCode()) + ")");
              }
            }
            out.println("    </td>");
            out.println("  </tr>");
          }
          out.println("  </tbody>");
          out.println("</table>");
        }

        List<ObservationReported> observationReportedList =
            getObservationList(dataSession, vaccinationReported);

        if (observationReportedList.size() != 0) {
          out.println("<h4>Observations</h4>");
          printObservations(out, observationReportedList);
        }
        out.println("  </div>");

      }
    } catch (Exception e) {
      e.printStackTrace(System.err);
    } finally {
      dataSession.close();
    }
    HomeServlet.doFooter(out, session);
    out.flush();
    out.close();
  }

  @SuppressWarnings("unchecked")
public List<ObservationReported> getObservationList(Session dataSession,
      VaccinationReported vaccinationReported) {
    List<ObservationReported> observationReportedList;
    {
      Query query = dataSession
          .createQuery("from ObservationReported where vaccinationReported = :vaccinationReported");
      query.setParameter("vaccinationReported", vaccinationReported);
      observationReportedList = query.list();
      Set<String> suppressSet = LoincIdentifier.getSuppressIdentifierCodeSet();
      for (Iterator<ObservationReported> it = observationReportedList.iterator(); it.hasNext();) {
        ObservationReported observationReported = it.next();
        if (suppressSet.contains(observationReported.getIdentifierCode())) {
          it.remove();
        }
      }
    }
    return observationReportedList;
  }

  public static void printMessageReceived(PrintWriter out, MessageReceived messageReceived) {
    SimpleDateFormat sdfTime = new SimpleDateFormat("MM/dd/yyyy HH:mm:ss");
    out.println("     <h3>" + Html.escape(messageReceived.getCategoryRequest()) + " - "
        + Html.escape(messageReceived.getCategoryResponse()) + " "
        + sdfTime.format(messageReceived.getReportedDate()) + "</h3>");
    out.println("     <pre>" + Html.escape(messageReceived.getMessageRequest()) + "</pre>");
    out.println("     <pre>" + Html.escape(messageReceived.getMessageResponse()) + "</pre>");
  }

}
